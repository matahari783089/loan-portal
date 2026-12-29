package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.example.loanportal.Caller;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.UserRole;
import com.example.loanportal.api.model.ActionRequest;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.exception.ActionNotPermittedException;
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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.times;

/**
 * LP-4 test cases for the action's role, checked in the service against the caller's roles (D-6), and for the expiry
 * job, which has no caller (D-8). Test cases from {@code docs/specs/LP-4-roles/test-cases.md}; the LP-2 test cases of
 * the same IDs are in {@link LoanApplicationServiceTest}. Every action against every role set is
 * {@link LoanActionPermissionPropertiesTest} (P-2).
 */
@ExtendWith(MockitoExtension.class)
class LoanApplicationServiceRolesTest {

	private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

	private static final Instant EARLIER = NOW.minusSeconds(3600);

	@Mock
	private LoanApplicationRepository repository;

	@Mock
	private LoanStatusChangeRepository history;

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

	// ---- The action's role (AC-7, AC-8, AC-9) ----

	@Test
	@DisplayName("LP-4 TC-7.1 W-9 A lending officer's SUBMIT of a Draft is performed, with the role Applicant in the history")
	void lendingOfficerSubmits() {
		given(this.currentUser.roles()).willReturn(EnumSet.of(UserRole.LENDING_OFFICER));
		LoanApplication draft = storedDraft(42L);

		ActionResult result = this.service.perform(42L,
				new ActionRequest(com.example.loanportal.api.model.LoanAction.SUBMIT));

		assertThat(result.application().getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.SUBMITTED);
		assertThat(draft.getStatus()).isEqualTo(LoanStatus.SUBMITTED);
		LoanStatusChange row = savedHistory(1).getFirst();
		assertThat(row.getAction()).isEqualTo(StatusChangeAction.SUBMIT);
		assertThat(row.getFromStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(row.getActorRole()).isEqualTo(ActorRole.APPLICANT);
		then(this.currentUser).should().roles();
	}

	@Test
	@DisplayName("LP-4 TC-7.2 A lending officer's WITHDRAW of a Submitted application is performed, with the role Applicant")
	void lendingOfficerWithdraws() {
		given(this.currentUser.roles()).willReturn(EnumSet.of(UserRole.LENDING_OFFICER));
		LoanApplication submitted = stored(42L, LoanStatus.SUBMITTED,
				change(42L, null, LoanStatus.DRAFT, StatusChangeAction.CREATE),
				change(42L, LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT));

		ActionResult result = this.service.perform(42L,
				new ActionRequest(com.example.loanportal.api.model.LoanAction.WITHDRAW));

		assertThat(result.created()).isFalse();
		assertThat(result.application().getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.WITHDRAWN);
		assertThat(submitted.getStatus()).isEqualTo(LoanStatus.WITHDRAWN);
		LoanStatusChange row = savedHistory(1).getFirst();
		assertThat(row.getAction()).isEqualTo(StatusChangeAction.WITHDRAW);
		assertThat(row.getFromStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.WITHDRAWN);
		assertThat(row.getActorRole()).isEqualTo(ActorRole.APPLICANT);
		then(this.currentUser).should().roles();
	}

	@Test
	@DisplayName("LP-4 TC-7.3 A lending officer's REINSTATE expires the Withdrawn application and returns a new Draft, both as Applicant")
	void lendingOfficerReinstates() {
		given(this.currentUser.roles()).willReturn(EnumSet.of(UserRole.LENDING_OFFICER));
		LoanApplication withdrawn = stored(42L, LoanStatus.WITHDRAWN,
				change(42L, null, LoanStatus.DRAFT, StatusChangeAction.CREATE),
				change(42L, LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT),
				change(42L, LoanStatus.SUBMITTED, LoanStatus.WITHDRAWN, StatusChangeAction.WITHDRAW));
		given(this.repository.save(any(LoanApplication.class)))
			.willAnswer(invocation -> withId(invocation.getArgument(0), 43L));

		ActionResult result = this.service.perform(42L,
				new ActionRequest(com.example.loanportal.api.model.LoanAction.REINSTATE));

		assertThat(result.created()).isTrue();
		assertThat(result.application().getId()).isEqualTo(43L);
		assertThat(result.application().getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.DRAFT);
		assertThat(withdrawn.getStatus()).isEqualTo(LoanStatus.EXPIRED);
		ArgumentCaptor<LoanApplication> draft = ArgumentCaptor.forClass(LoanApplication.class);
		then(this.repository).should().save(draft.capture());
		assertThat(draft.getValue().getStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(draft.getValue().getReinstatedFromId()).isEqualTo(42L);
		assertThat(savedHistory(2))
			.extracting(LoanStatusChange::getLoanApplicationId, LoanStatusChange::getAction,
					LoanStatusChange::getFromStatus, LoanStatusChange::getToStatus, LoanStatusChange::getActorRole)
			.containsExactly(
					tuple(42L, StatusChangeAction.REINSTATE, LoanStatus.WITHDRAWN, LoanStatus.EXPIRED,
							ActorRole.APPLICANT),
					tuple(43L, StatusChangeAction.REINSTATE, null, LoanStatus.DRAFT, ActorRole.APPLICANT));
		then(this.currentUser).should().roles();
	}

	@Test
	@DisplayName("LP-4 TC-8.1 W-7 A lending officer's APPROVE is refused with a 403 naming APPROVE, without calling the repository")
	void lendingOfficerCannotApprove() {
		given(this.currentUser.roles()).willReturn(EnumSet.of(UserRole.LENDING_OFFICER));

		assertThatExceptionOfType(ActionNotPermittedException.class)
			.isThrownBy(() -> this.service.perform(42L,
					new ActionRequest(com.example.loanportal.api.model.LoanAction.APPROVE)))
			.satisfies(ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(403);
				assertThat(ex.getBody().getStatus()).isEqualTo(403);
				assertThat(ex.getBody().getDetail()).contains("APPROVE");
				assertThat(ex.getBody().getProperties()).extractingByKey("action").hasToString("APPROVE");
			});
		then(this.repository).shouldHaveNoInteractions();
		then(this.history).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-8.2 An assessor's WITHDRAW is refused, naming WITHDRAW, without calling the repository")
	void assessorCannotWithdraw() {
		given(this.currentUser.roles()).willReturn(EnumSet.of(UserRole.ASSESSOR));

		assertThatExceptionOfType(ActionNotPermittedException.class)
			.isThrownBy(() -> this.service.perform(42L,
					new ActionRequest(com.example.loanportal.api.model.LoanAction.WITHDRAW)))
			.satisfies(ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(403);
				assertThat(ex.getBody().getDetail()).contains("WITHDRAW");
				assertThat(ex.getBody().getProperties()).extractingByKey("action").hasToString("WITHDRAW");
			});
		then(this.repository).shouldHaveNoInteractions();
		then(this.history).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-8.4 W-8 A manager's APPROVE in assessment is performed: Credit approved, role Assessor in the history")
	void managerApproves() {
		given(this.currentUser.roles()).willReturn(EnumSet.of(UserRole.MANAGER));
		LoanApplication inAssessment = storedInAssessment(42L);

		ActionResult result = this.service.perform(42L,
				new ActionRequest(com.example.loanportal.api.model.LoanAction.APPROVE));

		assertThat(result.application().getStatus())
			.isEqualTo(com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED);
		assertThat(inAssessment.getStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
		LoanStatusChange row = savedHistory(1).getFirst();
		assertThat(row.getAction()).isEqualTo(StatusChangeAction.APPROVE);
		assertThat(row.getFromStatus()).isEqualTo(LoanStatus.IN_ASSESSMENT);
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
		assertThat(row.getActorRole()).isEqualTo(ActorRole.ASSESSOR);
		then(this.currentUser).should().roles();
	}

	@Test
	@DisplayName("LP-4 TC-9.1 A caller who is both lending officer and assessor performs APPROVE, and then SUBMIT")
	void bothRolesPerformBoth() {
		given(this.currentUser.roles()).willReturn(EnumSet.of(UserRole.LENDING_OFFICER, UserRole.ASSESSOR));
		LoanApplication inAssessment = storedInAssessment(42L);
		LoanApplication draft = storedDraft(43L);

		ActionResult approved = this.service.perform(42L,
				new ActionRequest(com.example.loanportal.api.model.LoanAction.APPROVE));
		ActionResult submitted = this.service.perform(43L,
				new ActionRequest(com.example.loanportal.api.model.LoanAction.SUBMIT));

		assertThat(approved.application().getStatus())
			.isEqualTo(com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED);
		assertThat(submitted.application().getStatus())
			.isEqualTo(com.example.loanportal.api.model.LoanStatus.SUBMITTED);
		assertThat(inAssessment.getStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
		assertThat(draft.getStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(savedHistory(2)).extracting(LoanStatusChange::getLoanApplicationId, LoanStatusChange::getAction,
				LoanStatusChange::getActorRole)
			.containsExactly(tuple(42L, StatusChangeAction.APPROVE, ActorRole.ASSESSOR),
					tuple(43L, StatusChangeAction.SUBMIT, ActorRole.APPLICANT));
		then(this.currentUser).should(times(2)).roles();
	}

	// ---- The expiry job has no caller (AC-11, D-8) ----

	@Test
	@DisplayName("LP-4 TC-11.1 With no signed-in user, the expiry job expires a Draft past its 30 days, with role System")
	void expiryJobExpiresWithoutACaller() {
		Instant cutoff = NOW.minus(Duration.ofDays(30));
		LoanApplication draft = withId(new LoanApplication("Ada King", "ada@example.com", new BigDecimal("25000.00"),
				48, LoanStatus.DRAFT, cutoff.minus(Duration.ofDays(1))), 42L);
		given(this.repository.findIdsDueToExpire(Set.of(LoanStatus.DRAFT, LoanStatus.WITHDRAWN), cutoff))
			.willReturn(List.of(42L));
		given(this.repository.findById(42L)).willReturn(Optional.of(draft));
		given(this.history.findByLoanApplicationIdOrderByIdAsc(42L))
			.willReturn(List.of(LoanStatusChange.of(42L, null, LoanStatus.DRAFT, StatusChangeAction.CREATE,
					ActorRole.APPLICANT, cutoff.minus(Duration.ofDays(1)))));
		ApplicationExpiryJob job = new ApplicationExpiryJob(this.repository, this.service,
				Clock.fixed(NOW, ZoneOffset.UTC), "P30D");

		job.run();

		assertThat(draft.getStatus()).isEqualTo(LoanStatus.EXPIRED);
		assertThat(savedHistory(1)).singleElement().satisfies(row -> {
			assertThat(row.getFromStatus()).isEqualTo(LoanStatus.DRAFT);
			assertThat(row.getToStatus()).isEqualTo(LoanStatus.EXPIRED);
			assertThat(row.getAction()).isEqualTo(StatusChangeAction.EXPIRE);
			assertThat(row.getActorRole()).isEqualTo(ActorRole.SYSTEM);
		});
		then(this.currentUser).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("AC-11, D-12 A caller equal to the system caller, with no roles and no username, may not EXPIRE")
	void onlyTheSystemCallerItselfMayExpire() {
		LoanApplication draft = withId(new LoanApplication("Ada King", "ada@example.com", new BigDecimal("25000.00"),
				48, LoanStatus.DRAFT, NOW), 42L);
		given(this.repository.findById(42L)).willReturn(Optional.of(draft));
		Caller lookalike = new Caller(Set.of(), null);
		assertThat(lookalike).as("equal by value, but not the system caller itself").isEqualTo(Caller.SYSTEM);

		assertThatExceptionOfType(ActionNotPermittedException.class).isThrownBy(() -> this.service.act(42L,
				new com.example.loanportal.loan.service.ActionRequest(LoanAction.EXPIRE, null, null, null, null), lookalike));
		assertThat(draft.getStatus()).isEqualTo(LoanStatus.DRAFT);
		then(this.history).shouldHaveNoInteractions();
	}

	// ---- Helpers ----

	/** A Draft with its CREATE row. */
	private LoanApplication storedDraft(long id) {
		return stored(id, LoanStatus.DRAFT, change(id, null, LoanStatus.DRAFT, StatusChangeAction.CREATE));
	}

	/** An application in assessment, with the rows that took it there. */
	private LoanApplication storedInAssessment(long id) {
		return stored(id, LoanStatus.IN_ASSESSMENT, change(id, null, LoanStatus.DRAFT, StatusChangeAction.CREATE),
				change(id, LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT),
				change(id, LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT, StatusChangeAction.START_ASSESSMENT));
	}

	private LoanApplication stored(long id, LoanStatus status, LoanStatusChange... changes) {
		LoanApplication application = withId(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, status, EARLIER), id);
		given(this.repository.findById(id)).willReturn(Optional.of(application));
		given(this.history.findByLoanApplicationIdOrderByIdAsc(id)).willReturn(List.of(changes));
		return application;
	}

	private List<LoanStatusChange> savedHistory(int rows) {
		ArgumentCaptor<LoanStatusChange> captor = ArgumentCaptor.forClass(LoanStatusChange.class);
		then(this.history).should(times(rows)).save(captor.capture());
		return new ArrayList<>(captor.getAllValues());
	}

	private static LoanStatusChange change(long id, LoanStatus from, LoanStatus to, StatusChangeAction action) {
		ActorRole role = (action == StatusChangeAction.START_ASSESSMENT) ? ActorRole.ASSESSOR : ActorRole.APPLICANT;
		return LoanStatusChange.of(id, from, to, action, role, EARLIER);
	}

	private static LoanApplication withId(LoanApplication application, long id) {
		ReflectionTestUtils.setField(application, "id", id);
		return application;
	}

}
