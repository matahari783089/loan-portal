package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.UserRole;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.ReasonCode;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.exception.ActionNotPermittedException;
import com.example.loanportal.loan.exception.ApprovalLimitException;
import com.example.loanportal.loan.mapper.LoanApplicationMapper;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import com.example.loanportal.loan.repository.LoanStatusChangeRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;

import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.ErrorResponseException;

import static com.example.loanportal.loan.entity.LoanStatus.CONTRACT_SENT;
import static com.example.loanportal.loan.entity.LoanStatus.CONTRACT_SIGNED;
import static com.example.loanportal.loan.entity.LoanStatus.CREDIT_APPROVED;
import static com.example.loanportal.loan.entity.LoanStatus.DECLINED;
import static com.example.loanportal.loan.entity.LoanStatus.DRAFT;
import static com.example.loanportal.loan.entity.LoanStatus.EXPIRED;
import static com.example.loanportal.loan.entity.LoanStatus.IN_ASSESSMENT;
import static com.example.loanportal.loan.entity.LoanStatus.ON_HOLD;
import static com.example.loanportal.loan.entity.LoanStatus.SETTLED;
import static com.example.loanportal.loan.entity.LoanStatus.SUBMITTED;
import static com.example.loanportal.loan.entity.LoanStatus.WITHDRAWN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

/**
 * Properties P-3 and P-4 from {@code docs/specs/LP-4-roles/test-cases.md} (AC-8, AC-14, AC-15, AC-18; D-12, D-14),
 * with the default limit, {@code 250000.00}. The cases are finite, so every one is checked, each as one call with new
 * mocks; a failure's name is the case itself (the action or status, the role set and the amount), which is the
 * shortest path to it.
 * <ul>
 * <li>P-3: every action of the API, from a status that allows it with its input valid and no conditions, every set of
 * the four roles (16) and every amount (5): 12 × 16 × 5 cases of {@code act()}.</li>
 * <li>P-4: every status (11), every role set and every amount: 11 × 16 × 5 cases of the actions list.</li>
 * </ul>
 * The spec's tables are written out again here, so the test doesn't trust {@link LoanWorkflow}'s.
 */
class LoanActionRoleAndLimitPropertiesTest {

	private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

	private static final Instant EARLIER = NOW.minusSeconds(3600);

	private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

	/** {@code loanportal.approval.manager-limit}'s default (AC-14, D-11). */
	private static final BigDecimal LIMIT = new BigDecimal("250000.00");

	/** P-3's amounts: the API's minimum, the limit minus 0.01, the limit, the limit plus 0.01, the API's maximum. */
	private static final List<BigDecimal> AMOUNTS = List.of(new BigDecimal("1000.00"), new BigDecimal("249999.99"),
			LIMIT, new BigDecimal("250000.01"), new BigDecimal("500000.00"));

	private static final Set<LoanAction> APPLICANT_ACTIONS = EnumSet.of(LoanAction.SUBMIT, LoanAction.WITHDRAW,
			LoanAction.REINSTATE);

	private static final Set<LoanAction> ASSESSOR_ACTIONS = EnumSet.of(LoanAction.START_ASSESSMENT,
			LoanAction.APPROVE, LoanAction.DECLINE, LoanAction.SEND_CONTRACT, LoanAction.RECORD_SIGNATURE,
			LoanAction.RECORD_CONTRACT_NOT_SIGNED, LoanAction.PUT_ON_HOLD, LoanAction.RELEASE_HOLD,
			LoanAction.RECORD_SETTLEMENT);

	/** Who may perform each LP-2 role's actions: the second table in LP-4's "Access"; the System role, nobody. */
	private static final Map<Set<LoanAction>, Set<UserRole>> MAY_PERFORM = Map.of(APPLICANT_ACTIONS,
			EnumSet.of(UserRole.LENDING_OFFICER), ASSESSOR_ACTIONS, EnumSet.of(UserRole.ASSESSOR, UserRole.MANAGER),
			EnumSet.of(LoanAction.EXPIRE), EnumSet.noneOf(UserRole.class));

	/** LP-2's action table: the statuses each action is allowed from. */
	private static final Map<LoanAction, Set<LoanStatus>> FROM = Map.ofEntries(
			Map.entry(LoanAction.SUBMIT, EnumSet.of(DRAFT)),
			Map.entry(LoanAction.START_ASSESSMENT, EnumSet.of(SUBMITTED)),
			Map.entry(LoanAction.APPROVE, EnumSet.of(IN_ASSESSMENT)),
			Map.entry(LoanAction.DECLINE, EnumSet.of(IN_ASSESSMENT)),
			Map.entry(LoanAction.SEND_CONTRACT, EnumSet.of(CREDIT_APPROVED)),
			Map.entry(LoanAction.RECORD_SIGNATURE, EnumSet.of(CONTRACT_SENT)),
			Map.entry(LoanAction.RECORD_CONTRACT_NOT_SIGNED, EnumSet.of(CONTRACT_SENT)),
			Map.entry(LoanAction.PUT_ON_HOLD,
					EnumSet.of(SUBMITTED, IN_ASSESSMENT, CREDIT_APPROVED, CONTRACT_SENT, CONTRACT_SIGNED)),
			Map.entry(LoanAction.RELEASE_HOLD, EnumSet.of(ON_HOLD)),
			Map.entry(LoanAction.RECORD_SETTLEMENT, EnumSet.of(CONTRACT_SIGNED)),
			Map.entry(LoanAction.WITHDRAW, EnumSet.of(DRAFT, SUBMITTED, IN_ASSESSMENT, CREDIT_APPROVED, CONTRACT_SENT,
					CONTRACT_SIGNED, ON_HOLD)),
			Map.entry(LoanAction.REINSTATE, EnumSet.of(WITHDRAWN)),
			Map.entry(LoanAction.EXPIRE, EnumSet.of(DRAFT, WITHDRAWN)));

	/** P-3: the status each action is tried from, and where LP-2's table says it leads from there. */
	private static final Map<LoanAction, LoanStatus> TRIED_FROM = Map.ofEntries(
			Map.entry(LoanAction.SUBMIT, DRAFT), Map.entry(LoanAction.WITHDRAW, DRAFT),
			Map.entry(LoanAction.REINSTATE, WITHDRAWN), Map.entry(LoanAction.START_ASSESSMENT, SUBMITTED),
			Map.entry(LoanAction.APPROVE, IN_ASSESSMENT), Map.entry(LoanAction.DECLINE, IN_ASSESSMENT),
			Map.entry(LoanAction.SEND_CONTRACT, CREDIT_APPROVED), Map.entry(LoanAction.RECORD_SIGNATURE, CONTRACT_SENT),
			Map.entry(LoanAction.RECORD_CONTRACT_NOT_SIGNED, CONTRACT_SENT),
			Map.entry(LoanAction.PUT_ON_HOLD, IN_ASSESSMENT), Map.entry(LoanAction.RELEASE_HOLD, ON_HOLD),
			Map.entry(LoanAction.RECORD_SETTLEMENT, CONTRACT_SIGNED));

	private static final Map<LoanAction, LoanStatus> LEADS_TO = Map.ofEntries(
			Map.entry(LoanAction.SUBMIT, SUBMITTED), Map.entry(LoanAction.WITHDRAW, WITHDRAWN),
			Map.entry(LoanAction.REINSTATE, EXPIRED), Map.entry(LoanAction.START_ASSESSMENT, IN_ASSESSMENT),
			Map.entry(LoanAction.APPROVE, CREDIT_APPROVED), Map.entry(LoanAction.DECLINE, DECLINED),
			Map.entry(LoanAction.SEND_CONTRACT, CONTRACT_SENT), Map.entry(LoanAction.RECORD_SIGNATURE, CONTRACT_SIGNED),
			Map.entry(LoanAction.RECORD_CONTRACT_NOT_SIGNED, CREDIT_APPROVED), Map.entry(LoanAction.PUT_ON_HOLD, ON_HOLD),
			// Put on hold from In assessment, so released back to it.
			Map.entry(LoanAction.RELEASE_HOLD, IN_ASSESSMENT), Map.entry(LoanAction.RECORD_SETTLEMENT, SETTLED));

	// ---- P-3: act() performs an action exactly when the roles and the limit allow it ----

	@ParameterizedTest(name = "LP-4 P-3 {0} from its status, roles {1}, amount {2}")
	@MethodSource("everyActionRoleSetAndAmount")
	void actPerformsExactlyWhenTheRolesAndTheLimitAllow(LoanAction action, Set<UserRole> roles, BigDecimal amount) {
		Mocks mocks = new Mocks();
		LoanApplication application = mocks.stored(TRIED_FROM.get(action), amount);
		given(mocks.repository.save(any(LoanApplication.class)))
			.willAnswer(invocation -> withId(invocation.getArgument(0), 43L));
		String failure = action + " with roles " + roles + ", amount " + amount.toPlainString();

		Throwable thrown = catchThrowable(
				() -> mocks.service().act(42L, validRequest(action), new Caller(roles, "p3-caller")));

		boolean roleCovered = covers(roles, action);
		boolean limitPassed = withinTheLimit(roles, action, amount);
		if (roleCovered && limitPassed) {
			assertThat(thrown).as(failure + ": should be performed").isNull();
			assertThat(application.getStatus()).as(failure + ": status").isEqualTo(LEADS_TO.get(action));
			then(mocks.history).should(atLeastOnce()).save(any());
			return;
		}
		assertThat(thrown).as(failure + ": should be refused with a 403")
			.isInstanceOf(ErrorResponseException.class);
		assertThat(((ErrorResponseException) thrown).getStatusCode().value()).as(failure + ": status code")
			.isEqualTo(403);
		if (!roleCovered && limitPassed) {
			assertThat(thrown).as(failure + ": the action's role (AC-8)").isInstanceOf(ActionNotPermittedException.class);
			assertThat(((ActionNotPermittedException) thrown).getBody().getDetail()).as(failure + ": detail")
				.contains(action.name());
		}
		else if (roleCovered) {
			assertThat(thrown).as(failure + ": the limit (AC-14)").isInstanceOf(ApprovalLimitException.class);
			assertThat(((ApprovalLimitException) thrown).getBody().getDetail()).as(failure + ": detail")
				.isEqualTo("Approving an application above 250000.00 needs the Manager role");
		}
		else {
			// Both the role and the limit fail: the spec doesn't say which refusal wins, only that it is a 403.
			assertThat(thrown).as(failure + ": a role or limit refusal")
				.isInstanceOfAny(ActionNotPermittedException.class, ApprovalLimitException.class);
		}
		assertThat(application.getStatus()).as(failure + ": status unchanged").isEqualTo(TRIED_FROM.get(action));
		assertThat(application.getLastChangedAt()).as(failure + ": last change unchanged").isEqualTo(EARLIER);
		then(mocks.history).should(never()).save(any());
		then(mocks.repository).should(never()).save(any());
		then(mocks.auditLog).should(never()).recordStatusChange(org.mockito.ArgumentMatchers.anyLong(), any(), any(),
				any(), any());
	}

	// ---- P-4: the actions list is what the status allows and the caller passes act()'s checks for ----

	@ParameterizedTest(name = "LP-4 P-4 {0}, roles {1}, amount {2}")
	@MethodSource("everyStatusRoleSetAndAmount")
	void listIsWhatTheStatusAllowsAndTheCallerMayPerform(LoanStatus status, Set<UserRole> roles, BigDecimal amount) {
		Mocks mocks = new Mocks();
		mocks.stored(status, amount);
		given(mocks.currentUser.roles()).willReturn(roles);
		String failure = status + " with roles " + roles + ", amount " + amount.toPlainString();

		Set<String> listed = mocks.service()
			.availableActions(42L)
			.stream()
			.map(option -> option.getAction().name())
			.collect(Collectors.toCollection(TreeSet::new));

		Set<String> expected = FROM.entrySet()
			.stream()
			.filter(entry -> entry.getValue().contains(status))
			.map(Map.Entry::getKey)
			.filter(action -> covers(roles, action) && withinTheLimit(roles, action, amount))
			.map(LoanAction::name)
			.collect(Collectors.toCollection(TreeSet::new));
		assertThat(listed).as(failure + ": the actions listed").isEqualTo(expected);
	}

	// ---- The spec's rules ----

	/** Whether any of the caller's roles may perform the action's LP-2 role (AC-8, AC-9). */
	private static boolean covers(Set<UserRole> roles, LoanAction action) {
		Set<UserRole> allowed = MAY_PERFORM.entrySet()
			.stream()
			.filter(entry -> entry.getKey().contains(action))
			.map(Map.Entry::getValue)
			.findFirst()
			.orElseThrow(() -> new AssertionError(action + " isn't in the spec's table of actions and roles"));
		return roles.stream().anyMatch(allowed::contains);
	}

	/** {@code APPROVE} above the limit needs the Manager role; exactly the limit isn't above it (AC-14, AC-15). */
	private static boolean withinTheLimit(Set<UserRole> roles, LoanAction action, BigDecimal amount) {
		return action != LoanAction.APPROVE || amount.compareTo(LIMIT) <= 0 || roles.contains(UserRole.MANAGER);
	}

	// ---- Cases ----

	static Stream<Arguments> everyActionRoleSetAndAmount() {
		List<LoanAction> apiActions = Stream.of(com.example.loanportal.api.model.LoanAction.values())
			.map(action -> LoanAction.valueOf(action.name()))
			.toList();
		assertThat(apiActions).hasSize(12).doesNotContain(LoanAction.EXPIRE);
		return apiActions.stream()
			.flatMap(action -> roleSets().stream()
				.flatMap(set -> AMOUNTS.stream().map(amount -> Arguments.of(action, set, amount))));
	}

	static Stream<Arguments> everyStatusRoleSetAndAmount() {
		return Stream.of(LoanStatus.values())
			.flatMap(status -> roleSets().stream()
				.flatMap(set -> AMOUNTS.stream().map(amount -> Arguments.of(status, set, amount))));
	}

	/** Every subset of the four roles, including none. */
	private static List<Set<UserRole>> roleSets() {
		UserRole[] all = UserRole.values();
		List<Set<UserRole>> sets = new ArrayList<>();
		for (int mask = 0; mask < (1 << all.length); mask++) {
			Set<UserRole> set = EnumSet.noneOf(UserRole.class);
			for (int bit = 0; bit < all.length; bit++) {
				if ((mask & (1 << bit)) != 0) {
					set.add(all[bit]);
				}
			}
			sets.add(set);
		}
		assertThat(sets).hasSize(16).doesNotHaveDuplicates();
		return sets;
	}

	/** A request that passes LP-2's input rules for the action (LP-2 acceptance criteria, "Inputs"). */
	private static ActionRequest validRequest(LoanAction action) {
		return switch (action) {
			case DECLINE -> new ActionRequest(action, ReasonCode.AFFORDABILITY, null, null, null);
			case RECORD_CONTRACT_NOT_SIGNED -> new ActionRequest(action, ReasonCode.CONTRACT_EXPIRED, null, null, null);
			case PUT_ON_HOLD -> new ActionRequest(action, ReasonCode.AWAITING_DOCUMENTS, null, null, null);
			// Today, and not before the contract was sent (EARLIER, the same day).
			case RECORD_SIGNATURE -> new ActionRequest(action, null, null, LocalDate.ofInstant(NOW, ZoneOffset.UTC),
					"CT-1001");
			default -> new ActionRequest(action, null, null, null, null);
		};
	}

	/**
	 * The history that took a new application to the status, by actions LP-2 allows, so the workflow's state is the
	 * one a real application in that status has: On hold from In assessment, Withdrawn after it was submitted (so it
	 * can be reinstated), Expired by the expiry job.
	 */
	private static List<LoanStatusChange> historyTo(LoanStatus status) {
		List<LoanStatusChange> rows = new ArrayList<>();
		rows.add(change(null, DRAFT, StatusChangeAction.CREATE));
		switch (status) {
			case DRAFT -> {
			}
			case EXPIRED -> rows.add(change(DRAFT, EXPIRED, StatusChangeAction.EXPIRE));
			case WITHDRAWN -> {
				rows.add(change(DRAFT, SUBMITTED, StatusChangeAction.SUBMIT));
				rows.add(change(SUBMITTED, WITHDRAWN, StatusChangeAction.WITHDRAW));
			}
			default -> {
				List<LoanStatus> path = List.of(SUBMITTED, IN_ASSESSMENT, CREDIT_APPROVED, CONTRACT_SENT,
						CONTRACT_SIGNED, SETTLED);
				List<StatusChangeAction> actions = List.of(StatusChangeAction.SUBMIT,
						StatusChangeAction.START_ASSESSMENT, StatusChangeAction.APPROVE,
						StatusChangeAction.SEND_CONTRACT, StatusChangeAction.RECORD_SIGNATURE,
						StatusChangeAction.RECORD_SETTLEMENT);
				LoanStatus last = switch (status) {
					case ON_HOLD, DECLINED -> IN_ASSESSMENT;
					default -> status;
				};
				LoanStatus from = DRAFT;
				for (int i = 0; i <= path.indexOf(last); i++) {
					rows.add(change(from, path.get(i), actions.get(i)));
					from = path.get(i);
				}
				if (status == ON_HOLD) {
					rows.add(change(IN_ASSESSMENT, ON_HOLD, StatusChangeAction.PUT_ON_HOLD));
				}
				if (status == DECLINED) {
					rows.add(change(IN_ASSESSMENT, DECLINED, StatusChangeAction.DECLINE));
				}
			}
		}
		assertThat(rows.getLast().getToStatus()).as("the history ends in " + status).isEqualTo(status);
		return rows;
	}

	private static LoanStatusChange change(LoanStatus from, LoanStatus to, StatusChangeAction action) {
		ActorRole role = switch (action) {
			case CREATE, SUBMIT, WITHDRAW, REINSTATE -> ActorRole.APPLICANT;
			case EXPIRE -> ActorRole.SYSTEM;
			default -> ActorRole.ASSESSOR;
		};
		return LoanStatusChange.of(42L, from, to, action, role, EARLIER);
	}

	private static LoanApplication withId(LoanApplication application, long id) {
		ReflectionTestUtils.setField(application, "id", id);
		return application;
	}

	/** New mocks for each case, and the service over them. */
	private static final class Mocks {

		final LoanApplicationRepository repository = mock(LoanApplicationRepository.class);

		final LoanStatusChangeRepository history = mock(LoanStatusChangeRepository.class);

		final CurrentUser currentUser = mock(CurrentUser.class);

		final AuditLog auditLog = mock(AuditLog.class);

		LoanApplicationService service() {
			return new LoanApplicationService(this.repository, this.history, new LoanWorkflow(List.of(), CLOCK),
					this.currentUser, Mappers.getMapper(LoanApplicationMapper.class), CLOCK, this.auditLog,
					new LoanPortalProperties(ZoneOffset.UTC, new LoanPortalProperties.Approval(LIMIT)),
					org.mockito.Mockito.mock(FinancialDetailsService.class));
		}

		/** Application 42 in the status, for the amount, with the history that took it there. */
		LoanApplication stored(LoanStatus status, BigDecimal amount) {
			LoanApplication application = withId(new LoanApplication("Ada King", "ada@example.com", amount, 48,
					status, EARLIER), 42L);
			given(this.repository.findById(42L)).willReturn(Optional.of(application));
			given(this.history.findByLoanApplicationIdOrderByIdAsc(42L)).willReturn(historyTo(status));
			return application;
		}

	}

}
