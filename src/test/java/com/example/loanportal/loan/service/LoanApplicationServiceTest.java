package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.UserRole;
import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.ReasonCode;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.exception.ActionNotAllowedException;
import com.example.loanportal.loan.exception.ConditionsNotMetException;
import com.example.loanportal.loan.exception.InvalidActionInputException;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.mapper.LoanApplicationMapper;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import com.example.loanportal.loan.repository.LoanStatusChangeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

/**
 * The service with a real {@link LoanWorkflow} (no conditions) and mocked repositories: it creates Drafts, works out
 * the workflow's state from the history, applies decisions and writes the history (LP-2 D-3, D-4, D-8, D-11).
 */
@ExtendWith(MockitoExtension.class)
class LoanApplicationServiceTest {

	/** A caller whose roles cover every action, so these LP-2 tests run as before (LP-4 D-12). */
	private static final Caller EVERY_ROLE = new Caller(EnumSet.allOf(UserRole.class), "tester");

	private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

	private static final Instant EARLIER = NOW.minusSeconds(3600);

	@Mock
	private LoanApplicationRepository repository;

	@Mock
	private LoanStatusChangeRepository history;

	/** Stubbed only for the actions list, which lists the caller's actions (LP-4 D-14); no test here calls perform. */
	@Mock
	private CurrentUser currentUser;

	private LoanApplicationService service;

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		this.service = new LoanApplicationService(this.repository, this.history, new LoanWorkflow(List.of(), clock),
				this.currentUser, Mappers.getMapper(LoanApplicationMapper.class), clock, org.mockito.Mockito.mock(AuditLog.class), new LoanPortalProperties(ZoneOffset.UTC, new LoanPortalProperties.Approval(new BigDecimal("250000.00"))),
				org.mockito.Mockito.mock(FinancialDetailsService.class));
	}

	// ---- Status history (AC-32, AC-33) ----

	@Test
	void historyReturnsTheRowsNewestFirstAsTheRepositoryGivesThem() {
		given(this.repository.findById(42L)).willReturn(Optional.of(existing(LoanStatus.SUBMITTED)));
		given(this.history.findByLoanApplicationIdOrderByIdDesc(42L)).willReturn(List.of(
				new LoanStatusChange(42L, LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT,
						ActorRole.APPLICANT, null, null, null, null, NOW),
				new LoanStatusChange(42L, null, LoanStatus.DRAFT, StatusChangeAction.CREATE, ActorRole.APPLICANT, null,
						null, null, null, EARLIER)));

		var changes = this.service.history(42L);

		assertThat(changes).extracting(change -> change.getAction().name()).containsExactly("SUBMIT", "CREATE");
	}

	@Test
	@DisplayName("LP-2 TC-33.1 Reading the history of an unknown application throws not found")
	void historyThrowsWhenApplicationDoesNotExist() {
		given(this.repository.findById(999L)).willReturn(Optional.empty());

		assertThatExceptionOfType(LoanApplicationNotFoundException.class)
			.isThrownBy(() -> this.service.history(999L));
	}

	// ---- Creating and changing (AC-1 to AC-3) ----

	@Test
	@DisplayName("LP-2 TC-1.1 A new application is saved as a Draft, with a CREATE history row")
	void createSavesADraft() {
		savesWithId(42L);

		LoanApplicationResponse response = this.service.create(request("Ada King", "25000.00", 48));

		ArgumentCaptor<LoanApplication> saved = ArgumentCaptor.forClass(LoanApplication.class);
		then(this.repository).should().save(saved.capture());
		assertThat(saved.getValue().getStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(saved.getValue().getAmount()).isEqualByComparingTo("25000");
		assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
		assertThat(saved.getValue().getLastChangedAt()).isEqualTo(NOW);
		assertThat(response.getId()).isEqualTo(42L);
		assertThat(response.getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.DRAFT);
		LoanStatusChange row = savedHistory().getFirst();
		assertThat(row.getLoanApplicationId()).isEqualTo(42L);
		assertThat(row.getFromStatus()).isNull();
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(row.getAction()).isEqualTo(StatusChangeAction.CREATE);
		assertThat(row.getActorRole()).isEqualTo(ActorRole.APPLICANT);
	}

	@Test
	@DisplayName("LP-2 TC-2.1 A Draft's details can be changed, and its last change time moves")
	void updateChangesADraft() {
		LoanApplication draft = existing(LoanStatus.DRAFT);
		given(this.repository.findById(42L)).willReturn(Optional.of(draft));

		LoanApplicationResponse response = this.service.update(42L, request("Ada King", "30000.00", 60));

		assertThat(response.getAmount()).isEqualByComparingTo("30000");
		assertThat(response.getTermMonths()).isEqualTo(60);
		assertThat(response.getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.DRAFT);
		assertThat(draft.getLastChangedAt()).isEqualTo(NOW);
	}

	@Test
	@DisplayName("LP-2 TC-3.1 A Submitted application can't be changed, and the 409 names its status")
	void updateRejectsASubmittedApplication() {
		assertNotEditable(LoanStatus.SUBMITTED);
	}

	@Test
	@DisplayName("LP-2 TC-3.2 A Declined application can't be changed")
	void updateRejectsADeclinedApplication() {
		assertNotEditable(LoanStatus.DECLINED);
	}

	@Test
	void updateThrowsWhenApplicationDoesNotExist() {
		given(this.repository.findById(7L)).willReturn(Optional.empty());

		assertThatExceptionOfType(LoanApplicationNotFoundException.class)
			.isThrownBy(() -> this.service.update(7L, request("Ada King", "30000.00", 60)));
	}

	@Test
	void getReturnsMappedApplication() {
		given(this.repository.findById(42L)).willReturn(Optional.of(existing(LoanStatus.CREDIT_APPROVED)));

		LoanApplicationResponse response = this.service.get(42L);

		assertThat(response).isEqualTo(new LoanApplicationResponse(42L, "Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED,
				EARLIER.atOffset(ZoneOffset.UTC)));
	}

	@Test
	void getThrowsWhenApplicationDoesNotExist() {
		given(this.repository.findById(7L)).willReturn(Optional.empty());

		assertThatExceptionOfType(LoanApplicationNotFoundException.class).isThrownBy(() -> this.service.get(7L))
			.withMessageContaining("No loan application with id 7");
	}

	@Test
	@DisplayName("LP-2 TC-31.1 The list asks the repository for every application except Expired ones")
	void listLeavesOutExpired() {
		given(this.repository.findInStatuses(EnumSet.complementOf(EnumSet.of(LoanStatus.EXPIRED))))
			.willReturn(List.of(existing(LoanStatus.DRAFT)));

		assertThat(this.service.listLoanApplications(null)).extracting(LoanApplicationResponse::getStatus)
			.containsExactly(com.example.loanportal.api.model.LoanStatus.DRAFT);
	}

	@Test
	void listReturnsEmptyListWhenThereAreNoApplications() {
		given(this.repository.findInStatuses(EnumSet.complementOf(EnumSet.of(LoanStatus.EXPIRED)))).willReturn(List.of());

		assertThat(this.service.listLoanApplications(null)).isEmpty();
	}

	@Test
	@DisplayName("LP-2 TC-34.3 The list of On hold applications asks the repository for On hold, and is empty when there are none")
	void listByStatusAsksTheRepositoryForThatStatus() {
		assertThat(this.service.listLoanApplications(com.example.loanportal.api.model.LoanStatus.ON_HOLD)).isEmpty();

		then(this.repository).should().findInStatuses(EnumSet.of(LoanStatus.ON_HOLD));
	}

	@Test
	@DisplayName("LP-2 TC-36.1 The list of Expired applications is empty, without asking the repository")
	void listOfExpiredIsEmptyWithoutAQuery() {
		assertThat(this.service.listLoanApplications(com.example.loanportal.api.model.LoanStatus.EXPIRED)).isEmpty();

		then(this.repository).shouldHaveNoInteractions();
	}

	// ---- Actions: the change and its history (AC-5 to AC-16, AC-25) ----

	@Test
	@DisplayName("LP-2 TC-5.1 SUBMIT changes a Draft to Submitted and writes its history row")
	void submit() {
		LoanApplication draft = stored(LoanStatus.DRAFT, change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE));

		ActionResult result = this.service.act(42L, request(LoanAction.SUBMIT), EVERY_ROLE);

		assertThat(result.created()).isFalse();
		assertThat(result.application().getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.SUBMITTED);
		assertThat(draft.getStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(draft.getLastChangedAt()).isEqualTo(NOW);
		LoanStatusChange row = savedHistory().getFirst();
		assertThat(row.getFromStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(row.getAction()).isEqualTo(StatusChangeAction.SUBMIT);
		assertThat(row.getActorRole()).isEqualTo(ActorRole.APPLICANT);
		assertThat(row.getChangedAt()).isEqualTo(NOW);
	}

	@Test
	@DisplayName("LP-2 TC-9.1 DECLINE stores its reason code and text in the history row")
	void declineStoresTheReason() {
		stored(LoanStatus.IN_ASSESSMENT, change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE),
				change(LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT),
				change(LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT, StatusChangeAction.START_ASSESSMENT));

		this.service.act(42L, new ActionRequest(LoanAction.DECLINE, ReasonCode.CREDIT_HISTORY, "Two defaults", null,
				null), EVERY_ROLE);

		LoanStatusChange row = savedHistory().getFirst();
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.DECLINED);
		assertThat(row.getReasonCode()).isEqualTo(ReasonCode.CREDIT_HISTORY);
		assertThat(row.getReasonText()).isEqualTo("Two defaults");
		assertThat(row.getActorRole()).isEqualTo(ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-11.1 RECORD_SIGNATURE checks the date against the SEND_CONTRACT row and stores the evidence")
	void recordSignature() {
		stored(LoanStatus.CONTRACT_SENT, change(LoanStatus.CREDIT_APPROVED, LoanStatus.CONTRACT_SENT,
				StatusChangeAction.SEND_CONTRACT, Instant.parse("2026-12-10T03:00:00Z")));

		this.service.act(42L, new ActionRequest(LoanAction.RECORD_SIGNATURE, null, null, LocalDate.of(2026, 12, 12),
				"CT-1001"), EVERY_ROLE);

		LoanStatusChange row = savedHistory().getFirst();
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.CONTRACT_SIGNED);
		assertThat(row.getSignedOn()).isEqualTo(LocalDate.of(2026, 12, 12));
		assertThat(row.getDocumentReference()).isEqualTo("CT-1001");
	}

	@Test
	@DisplayName("LP-2 TC-24.3 A signature dated before the SEND_CONTRACT row is rejected, and nothing is written")
	void signatureBeforeTheContractWasSent() {
		stored(LoanStatus.CONTRACT_SENT, change(LoanStatus.CREDIT_APPROVED, LoanStatus.CONTRACT_SENT,
				StatusChangeAction.SEND_CONTRACT, Instant.parse("2026-12-10T03:00:00Z")));

		assertThatExceptionOfType(InvalidActionInputException.class)
			.isThrownBy(() -> this.service.act(42L, new ActionRequest(LoanAction.RECORD_SIGNATURE, null, null,
					LocalDate.of(2026, 12, 9), "CT-1001"), EVERY_ROLE));
		then(this.history).should(never()).save(any());
	}

	@Test
	@DisplayName("LP-2 TC-38.3 The contract-sent date is the Sydney date, so a signature dated the UTC day before is rejected")
	void contractSentDateIsTheSydneyDate() {
		// Sent 23 Dec 08:00 in Sydney, which is 22 Dec 21:00 UTC; now 23 Dec 10:00 in Sydney (INC-37).
		Clock sydney = Clock.fixed(Instant.parse("2026-12-22T23:00:00Z"), ZoneId.of("Australia/Sydney"));
		LoanApplicationService inSydney = new LoanApplicationService(this.repository, this.history,
				new LoanWorkflow(List.of(), sydney), this.currentUser, Mappers.getMapper(LoanApplicationMapper.class),
				sydney, org.mockito.Mockito.mock(AuditLog.class), new LoanPortalProperties(ZoneOffset.UTC, new LoanPortalProperties.Approval(new BigDecimal("250000.00"))),
				org.mockito.Mockito.mock(FinancialDetailsService.class));
		stored(LoanStatus.CONTRACT_SENT, change(LoanStatus.CREDIT_APPROVED, LoanStatus.CONTRACT_SENT,
				StatusChangeAction.SEND_CONTRACT, Instant.parse("2026-12-22T21:00:00Z")));

		assertThatExceptionOfType(InvalidActionInputException.class)
			.isThrownBy(() -> inSydney.act(42L, new ActionRequest(LoanAction.RECORD_SIGNATURE, null, null,
					LocalDate.of(2026, 12, 22), "CT-1001"), EVERY_ROLE))
			.satisfies(ex -> assertThat(ex.getBody().getDetail()).contains("signedOn")
				.contains("before the contract was sent on 2026-12-23"));
		then(this.history).should(never()).save(any());
	}

	@Test
	@DisplayName("LP-2 TC-14.1 RELEASE_HOLD returns to the status in the PUT_ON_HOLD row")
	void releaseHoldUsesTheHistory() {
		LoanApplication onHold = stored(LoanStatus.ON_HOLD,
				change(LoanStatus.CREDIT_APPROVED, LoanStatus.CONTRACT_SENT, StatusChangeAction.SEND_CONTRACT),
				change(LoanStatus.CONTRACT_SENT, LoanStatus.ON_HOLD, StatusChangeAction.PUT_ON_HOLD));

		this.service.act(42L, request(LoanAction.RELEASE_HOLD), EVERY_ROLE);

		assertThat(onHold.getStatus()).isEqualTo(LoanStatus.CONTRACT_SENT);
	}

	@Test
	@DisplayName("LP-2 TC-19.1 Repeating the action that made the latest change writes nothing")
	void repeatWritesNothing() {
		LoanApplication approved = stored(LoanStatus.CREDIT_APPROVED,
				change(LoanStatus.IN_ASSESSMENT, LoanStatus.CREDIT_APPROVED, StatusChangeAction.APPROVE));

		ActionResult result = this.service.act(42L, request(LoanAction.APPROVE), EVERY_ROLE);

		assertThat(result.created()).isFalse();
		assertThat(approved.getStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
		assertThat(approved.getLastChangedAt()).isEqualTo(EARLIER);
		then(this.history).should(never()).save(any());
	}

	// ---- Reinstating (AC-17, AC-19, AC-30) ----

	@Test
	@DisplayName("LP-2 TC-17.1 REINSTATE expires the original and makes a new Draft linked to it, each with a history row")
	void reinstate() {
		LoanApplication withdrawn = stored(LoanStatus.WITHDRAWN,
				change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE),
				change(LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT),
				change(LoanStatus.SUBMITTED, LoanStatus.WITHDRAWN, StatusChangeAction.WITHDRAW));
		savesWithId(43L);

		ActionResult result = this.service.act(42L, request(LoanAction.REINSTATE), EVERY_ROLE);

		assertThat(result.created()).isTrue();
		assertThat(result.application().getId()).isEqualTo(43L);
		assertThat(result.application().getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.DRAFT);
		assertThat(result.application().getAmount()).isEqualByComparingTo("25000");
		assertThat(withdrawn.getStatus()).isEqualTo(LoanStatus.EXPIRED);
		ArgumentCaptor<LoanApplication> draft = ArgumentCaptor.forClass(LoanApplication.class);
		then(this.repository).should().save(draft.capture());
		assertThat(draft.getValue().getReinstatedFromId()).isEqualTo(42L);
		List<LoanStatusChange> rows = savedHistory(2);
		assertThat(rows).extracting(LoanStatusChange::getLoanApplicationId).containsExactly(42L, 43L);
		assertThat(rows).extracting(LoanStatusChange::getFromStatus).containsExactly(LoanStatus.WITHDRAWN, null);
		assertThat(rows).extracting(LoanStatusChange::getToStatus)
			.containsExactly(LoanStatus.EXPIRED, LoanStatus.DRAFT);
		assertThat(rows).extracting(LoanStatusChange::getAction)
			.containsOnly(StatusChangeAction.REINSTATE);
	}

	@Test
	@DisplayName("LP-2 TC-19.3 REINSTATE again returns the Draft it made and writes nothing")
	void reinstateAgain() {
		stored(LoanStatus.EXPIRED, change(LoanStatus.SUBMITTED, LoanStatus.WITHDRAWN, StatusChangeAction.WITHDRAW),
				change(LoanStatus.WITHDRAWN, LoanStatus.EXPIRED, StatusChangeAction.REINSTATE));
		LoanApplication draft = withId(new LoanApplication("Ada King", "ada@example.com", new BigDecimal("25000.00"),
				48, LoanStatus.DRAFT, EARLIER), 43L);
		given(this.repository.findByReinstatedFromId(42L)).willReturn(Optional.of(draft));

		ActionResult result = this.service.act(42L, request(LoanAction.REINSTATE), EVERY_ROLE);

		assertThat(result.created()).isFalse();
		assertThat(result.application().getId()).isEqualTo(43L);
		then(this.history).should(never()).save(any());
		then(this.repository).should(never()).save(any());
	}

	@Test
	@DisplayName("LP-2 TC-30.1 REINSTATE of an application withdrawn as a Draft is rejected, and nothing is written")
	void reinstateNeverSubmitted() {
		stored(LoanStatus.WITHDRAWN, change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE),
				change(LoanStatus.DRAFT, LoanStatus.WITHDRAWN, StatusChangeAction.WITHDRAW));

		assertThatExceptionOfType(ConditionsNotMetException.class)
			.isThrownBy(() -> this.service.act(42L, request(LoanAction.REINSTATE), EVERY_ROLE));
		then(this.history).should(never()).save(any());
		then(this.repository).should(never()).save(any());
	}

	@Test
	@DisplayName("LP-2 TC-17.4 A migrated Submitted application, withdrawn, counts as submitted, so it can be reinstated")
	void reinstateMigrated() {
		stored(LoanStatus.WITHDRAWN, change(null, LoanStatus.SUBMITTED, StatusChangeAction.MIGRATED),
				change(LoanStatus.SUBMITTED, LoanStatus.WITHDRAWN, StatusChangeAction.WITHDRAW));
		savesWithId(43L);

		assertThat(this.service.act(42L, request(LoanAction.REINSTATE), EVERY_ROLE).created()).isTrue();
	}

	@Test
	@DisplayName("LP-2 TC-19.4 The entry that made a reinstated Draft is not a change, so REINSTATE on it is no repeat")
	void reinstatedDraftIsNotARepeat() {
		stored(LoanStatus.DRAFT, change(null, LoanStatus.DRAFT, StatusChangeAction.REINSTATE));

		assertThatExceptionOfType(ActionNotAllowedException.class)
			.isThrownBy(() -> this.service.act(42L, request(LoanAction.REINSTATE), EVERY_ROLE));
	}

	@Test
	@DisplayName("LP-2 TC-22.1 The available actions for a Draft are SUBMIT and WITHDRAW")
	void availableActions() {
		// LP-4 D-14 lists only the caller's actions: a caller with every role sees all of them, as LP-2 lists them.
		// Lenient until the list asks for the roles (LP-4 task 13).
		lenient().when(this.currentUser.roles()).thenReturn(EnumSet.allOf(UserRole.class));
		stored(LoanStatus.DRAFT, change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE));

		assertThat(this.service.availableActions(42L))
			.extracting(com.example.loanportal.api.model.ActionOption::getAction)
			.containsExactly(com.example.loanportal.api.model.LoanAction.SUBMIT,
					com.example.loanportal.api.model.LoanAction.WITHDRAW);
	}

	@Test
	@DisplayName("LP-2 TC-26.1 An action on an application that doesn't exist is a 404")
	void actOnMissingApplication() {
		given(this.repository.findById(999L)).willReturn(Optional.empty());

		assertThatExceptionOfType(LoanApplicationNotFoundException.class)
			.isThrownBy(() -> this.service.act(999L, request(LoanAction.SUBMIT), EVERY_ROLE));
		assertThatExceptionOfType(LoanApplicationNotFoundException.class)
			.isThrownBy(() -> this.service.availableActions(999L));
	}

	// ---- Expiry (AC-28, D-16) ----

	@Test
	@DisplayName("LP-2 TC-28.1 A Draft last changed at the cutoff is expired by the System, with its history row")
	void expiresADueDraft() {
		LoanApplication draft = stored(LoanStatus.DRAFT, change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE));

		assertThat(this.service.expire(42L, EARLIER)).isTrue();

		assertThat(draft.getStatus()).isEqualTo(LoanStatus.EXPIRED);
		assertThat(savedHistory()).singleElement().satisfies(row -> {
			assertThat(row.getFromStatus()).isEqualTo(LoanStatus.DRAFT);
			assertThat(row.getToStatus()).isEqualTo(LoanStatus.EXPIRED);
			assertThat(row.getAction()).isEqualTo(StatusChangeAction.EXPIRE);
			assertThat(row.getActorRole()).isEqualTo(ActorRole.SYSTEM);
		});
	}

	@Test
	@DisplayName("LP-2 TC-28.5 An application changed after the job's search is left as it is")
	void leavesAnApplicationChangedSinceTheSearch() {
		LoanApplication draft = existing(LoanStatus.DRAFT);
		given(this.repository.findById(42L)).willReturn(Optional.of(draft));

		assertThat(this.service.expire(42L, EARLIER.minusSeconds(1))).isFalse();

		assertThat(draft.getStatus()).isEqualTo(LoanStatus.DRAFT);
		then(this.history).should(never()).save(any());
	}

	@Test
	@DisplayName("LP-2 TC-28.5 An application submitted after the job's search is left as it is")
	void leavesAnApplicationSubmittedSinceTheSearch() {
		LoanApplication submitted = existing(LoanStatus.SUBMITTED);
		given(this.repository.findById(42L)).willReturn(Optional.of(submitted));

		assertThat(this.service.expire(42L, NOW)).isFalse();

		assertThat(submitted.getStatus()).isEqualTo(LoanStatus.SUBMITTED);
		then(this.history).should(never()).save(any());
	}

	// ---- Helpers ----

	private void assertNotEditable(LoanStatus status) {
		LoanApplication existing = existing(status);
		given(this.repository.findById(42L)).willReturn(Optional.of(existing));

		assertThatExceptionOfType(LoanApplicationNotEditableException.class)
			.isThrownBy(() -> this.service.update(42L, request("Grace Hopper", "30000.00", 60)))
			.satisfies(ex -> assertThat(ex.getBody().getDetail()).contains(status.name()));
		assertThat(existing.getApplicantName()).isEqualTo("Ada King");
	}

	/** Application 42 in the given status, with the given history. */
	private LoanApplication stored(LoanStatus status, LoanStatusChange... changes) {
		LoanApplication application = existing(status);
		given(this.repository.findById(42L)).willReturn(Optional.of(application));
		given(this.history.findByLoanApplicationIdOrderByIdAsc(42L)).willReturn(List.of(changes));
		return application;
	}

	/** The repository saves a new application with the given ID. */
	private void savesWithId(long id) {
		given(this.repository.save(any(LoanApplication.class)))
			.willAnswer(invocation -> withId(invocation.getArgument(0), id));
	}

	private List<LoanStatusChange> savedHistory() {
		return savedHistory(1);
	}

	private List<LoanStatusChange> savedHistory(int rows) {
		ArgumentCaptor<LoanStatusChange> captor = ArgumentCaptor.forClass(LoanStatusChange.class);
		then(this.history).should(times(rows)).save(captor.capture());
		return new ArrayList<>(captor.getAllValues());
	}

	private static LoanStatusChange change(LoanStatus from, LoanStatus to, StatusChangeAction action) {
		return change(from, to, action, EARLIER);
	}

	private static LoanStatusChange change(LoanStatus from, LoanStatus to, StatusChangeAction action, Instant at) {
		return LoanStatusChange.of(42L, from, to, action, ActorRole.APPLICANT, at);
	}

	private static ActionRequest request(LoanAction action) {
		return new ActionRequest(action, null, null, null, null);
	}

	private static LoanApplicationRequest request(String name, String amount, int termMonths) {
		return new LoanApplicationRequest(name, "ada@example.com", new BigDecimal(amount), termMonths);
	}

	private static LoanApplication existing(LoanStatus status) {
		return withId(new LoanApplication("Ada King", "ada@example.com", new BigDecimal("25000.00"), 48, status,
				EARLIER), 42L);
	}

	private static LoanApplication withId(LoanApplication application, long id) {
		ReflectionTestUtils.setField(application, "id", id);
		return application;
	}

}
