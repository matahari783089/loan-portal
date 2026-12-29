package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.UserRole;
import com.example.loanportal.api.model.ActionOption;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.exception.ActionNotAllowedException;
import com.example.loanportal.loan.exception.ApprovalLimitException;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

/**
 * LP-4 part 2 test cases for the approval limit (AC-14, AC-15, D-11, D-12) and the actions list by role (AC-18, D-14),
 * in the service with a real {@link LoanWorkflow} (no conditions) and mocked repositories. The limit is the default,
 * {@code 250000.00}. Every action, role set and amount is {@link LoanActionRoleAndLimitPropertiesTest} (P-3, P-4).
 */
@ExtendWith(MockitoExtension.class)
class LoanApplicationServiceApprovalTest {

	private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

	private static final Instant EARLIER = NOW.minusSeconds(3600);

	/** W-14's detail: the limit at scale 2 (D-11). */
	private static final String LIMIT_DETAIL = "Approving an application above 250000.00 needs the Manager role";

	@Mock
	private LoanApplicationRepository repository;

	@Mock
	private LoanStatusChangeRepository history;

	@Mock
	private CurrentUser currentUser;

	@Mock
	private AuditLog auditLog;

	private LoanApplicationService service;

	@BeforeEach
	void setUp() {
		Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
		this.service = new LoanApplicationService(this.repository, this.history, new LoanWorkflow(List.of(), clock),
				this.currentUser, Mappers.getMapper(LoanApplicationMapper.class), clock, this.auditLog,
				new LoanPortalProperties(ZoneOffset.UTC,
						new LoanPortalProperties.Approval(new BigDecimal("250000.00"))),
						org.mockito.Mockito.mock(FinancialDetailsService.class));
	}

	// ---- The approval limit (AC-14, AC-15) ----

	@Test
	@DisplayName("LP-4 TC-14.1 W-14 An assessor's APPROVE of 250000.01 is refused naming the limit; still In assessment, no history row")
	void assessorAboveTheLimitIsRefused() {
		roles(UserRole.ASSESSOR);
		LoanApplication inAssessment = storedInAssessment(42L, "250000.01");

		assertThatExceptionOfType(ApprovalLimitException.class)
			.isThrownBy(() -> this.service.perform(42L,
					new com.example.loanportal.api.model.ActionRequest(com.example.loanportal.api.model.LoanAction.APPROVE)))
			.satisfies(ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(403);
				assertThat(ex.getBody().getStatus()).isEqualTo(403);
				assertThat(ex.getBody().getDetail()).isEqualTo(LIMIT_DETAIL);
			});
		assertUnchanged(inAssessment);
	}

	@Test
	@DisplayName("LP-4 TC-14.2 W-16 An assessor's APPROVE of exactly 250000.00 is performed: Credit approved")
	void assessorAtTheLimitApproves() {
		roles(UserRole.ASSESSOR);
		LoanApplication inAssessment = storedInAssessment(42L, "250000.00");

		ActionResult result = this.service.perform(42L,
				new com.example.loanportal.api.model.ActionRequest(com.example.loanportal.api.model.LoanAction.APPROVE));

		assertThat(result.application().getStatus())
			.isEqualTo(com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED);
		assertThat(inAssessment.getStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
		LoanStatusChange row = savedHistory(1).getFirst();
		assertThat(row.getAction()).isEqualTo(StatusChangeAction.APPROVE);
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
	}

	@Test
	@DisplayName("LP-4 TC-14.4 act() called directly with an assessor Caller refuses APPROVE of 250000.01, changing nothing")
	void actChecksTheLimitItself() {
		LoanApplication inAssessment = storedInAssessment(42L, "250000.01");

		assertThatExceptionOfType(ApprovalLimitException.class)
			.isThrownBy(() -> this.service.act(42L, new ActionRequest(LoanAction.APPROVE, null, null, null, null),
					new Caller(EnumSet.of(UserRole.ASSESSOR), "assessor")))
			.satisfies(ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(403);
				assertThat(ex.getBody().getDetail()).isEqualTo(LIMIT_DETAIL);
			});
		assertUnchanged(inAssessment);
		then(this.currentUser).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-15.1 W-15 A manager's APPROVE of 250000.01 is performed: Credit approved, role Assessor in the history")
	void managerAboveTheLimitApproves() {
		roles(UserRole.MANAGER);
		LoanApplication inAssessment = storedInAssessment(42L, "250000.01");

		ActionResult result = this.service.perform(42L,
				new com.example.loanportal.api.model.ActionRequest(com.example.loanportal.api.model.LoanAction.APPROVE));

		assertThat(result.application().getStatus())
			.isEqualTo(com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED);
		assertThat(inAssessment.getStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
		LoanStatusChange row = savedHistory(1).getFirst();
		assertThat(row.getAction()).isEqualTo(StatusChangeAction.APPROVE);
		assertThat(row.getFromStatus()).isEqualTo(LoanStatus.IN_ASSESSMENT);
		assertThat(row.getToStatus()).isEqualTo(LoanStatus.CREDIT_APPROVED);
		assertThat(row.getActorRole()).isEqualTo(ActorRole.ASSESSOR);
	}

	// ---- The actions list by role (AC-18, D-14) ----

	@Test
	@DisplayName("LP-4 TC-18.1 W-17 In assessment at 300000.00, an assessor is offered DECLINE and PUT_ON_HOLD, not APPROVE")
	void assessorsListAboveTheLimit() {
		roles(UserRole.ASSESSOR);
		storedInAssessment(42L, "300000.00");

		assertThat(listedActions(42L)).containsExactlyInAnyOrder(com.example.loanportal.api.model.LoanAction.DECLINE,
				com.example.loanportal.api.model.LoanAction.PUT_ON_HOLD);
	}

	@Test
	@DisplayName("LP-4 TC-18.1 W-17 In assessment at 300000.00, a manager is offered APPROVE, DECLINE and PUT_ON_HOLD")
	void managersListAboveTheLimit() {
		roles(UserRole.MANAGER);
		storedInAssessment(42L, "300000.00");

		assertThat(listedActions(42L)).containsExactlyInAnyOrder(com.example.loanportal.api.model.LoanAction.APPROVE,
				com.example.loanportal.api.model.LoanAction.DECLINE,
				com.example.loanportal.api.model.LoanAction.PUT_ON_HOLD);
	}

	@Test
	@DisplayName("LP-4 TC-18.1 W-17 In assessment at 300000.00, a lending officer is offered WITHDRAW only")
	void lendingOfficersListAboveTheLimit() {
		roles(UserRole.LENDING_OFFICER);
		storedInAssessment(42L, "300000.00");

		assertThat(listedActions(42L)).containsExactly(com.example.loanportal.api.model.LoanAction.WITHDRAW);
	}

	@Test
	@DisplayName("LP-4 TC-18.2 In assessment at 300000.00, an assessor's SEND_CONTRACT is a 409 whose availableActions are DECLINE and PUT_ON_HOLD")
	@SuppressWarnings("unchecked")
	void conflictListsOnlyWhatTheCallerMayPerform() {
		roles(UserRole.ASSESSOR);
		LoanApplication inAssessment = storedInAssessment(42L, "300000.00");

		assertThatExceptionOfType(ActionNotAllowedException.class)
			.isThrownBy(() -> this.service.perform(42L, new com.example.loanportal.api.model.ActionRequest(
					com.example.loanportal.api.model.LoanAction.SEND_CONTRACT)))
			.satisfies(ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(409);
				assertThat(ex.getBody().getProperties()).isNotNull();
				assertThat((List<Object>) ex.getBody().getProperties().get("availableActions"))
					.containsExactlyInAnyOrder(LoanAction.DECLINE, LoanAction.PUT_ON_HOLD);
			});
		assertUnchanged(inAssessment);
	}

	// ---- Helpers ----

	/**
	 * The caller's roles. Lenient: until the actions list is filtered (task 13), {@code availableActions} doesn't ask
	 * for them, and a strict stub would fail the test for that rather than for the list.
	 */
	private void roles(UserRole... roles) {
		lenient().when(this.currentUser.roles()).thenReturn(EnumSet.copyOf(List.of(roles)));
	}

	private List<com.example.loanportal.api.model.LoanAction> listedActions(long id) {
		return this.service.availableActions(id).stream().map(ActionOption::getAction).toList();
	}

	/** An application in assessment for the amount, with the rows that took it there. */
	private LoanApplication storedInAssessment(long id, String amount) {
		LoanApplication application = withId(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal(amount), 48, LoanStatus.IN_ASSESSMENT, EARLIER), id);
		given(this.repository.findById(id)).willReturn(Optional.of(application));
		lenient().when(this.history.findByLoanApplicationIdOrderByIdAsc(id))
			.thenReturn(List.of(change(id, null, LoanStatus.DRAFT, StatusChangeAction.CREATE, ActorRole.APPLICANT),
					change(id, LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT, ActorRole.APPLICANT),
					change(id, LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT, StatusChangeAction.START_ASSESSMENT,
							ActorRole.ASSESSOR)));
		return application;
	}

	/** Nothing changed: the status, its time, no history row, no new application, no status change event. */
	private void assertUnchanged(LoanApplication application) {
		assertThat(application.getStatus()).isEqualTo(LoanStatus.IN_ASSESSMENT);
		assertThat(application.getLastChangedAt()).isEqualTo(EARLIER);
		then(this.history).should(never()).save(any());
		then(this.repository).should(never()).save(any());
		then(this.auditLog).should(never()).recordStatusChange(anyLong(), anyString(), any(), anyString(), any());
	}

	private List<LoanStatusChange> savedHistory(int rows) {
		ArgumentCaptor<LoanStatusChange> captor = ArgumentCaptor.forClass(LoanStatusChange.class);
		then(this.history).should(times(rows)).save(captor.capture());
		return new ArrayList<>(captor.getAllValues());
	}

	private static LoanStatusChange change(long id, LoanStatus from, LoanStatus to, StatusChangeAction action,
			ActorRole role) {
		return LoanStatusChange.of(id, from, to, action, role, EARLIER);
	}

	private static LoanApplication withId(LoanApplication application, long id) {
		ReflectionTestUtils.setField(application, "id", id);
		return application;
	}

}
