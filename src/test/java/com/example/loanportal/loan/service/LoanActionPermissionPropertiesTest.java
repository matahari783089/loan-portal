package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.UserRole;
import com.example.loanportal.api.model.ActionRequest;
import com.example.loanportal.api.model.LoanAction;
import com.example.loanportal.loan.exception.ActionNotPermittedException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.mapper.LoanApplicationMapper;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import com.example.loanportal.loan.repository.LoanStatusChangeRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

/**
 * Property P-2 from {@code docs/specs/LP-4-roles/test-cases.md} (AC-7, AC-8, AC-9): for every action in the API's
 * {@code LoanAction} and every set of the four roles (all 16, including none), the service gets past the role check
 * exactly when the set covers the action's LP-2 role, and otherwise throws {@link ActionNotPermittedException}
 * naming the action, without calling either repository. The cases are finite, so every one is checked; each is a
 * single call, and a failure names the action and the role set.
 * <p>
 * Application 42 doesn't exist, so a call that gets past the role check ends in
 * {@link LoanApplicationNotFoundException} from the lookup: that is "performed" here, since what the workflow then
 * does is LP-2's and tested there. The System role ({@code EXPIRE}) isn't in the API's {@code LoanAction}, so no
 * caller can ask for it through {@code perform}.
 */
class LoanActionPermissionPropertiesTest {

	private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-15T09:00:00Z"), ZoneOffset.UTC);

	private static final Set<LoanAction> APPLICANT_ACTIONS = EnumSet.of(LoanAction.SUBMIT, LoanAction.WITHDRAW,
			LoanAction.REINSTATE);

	private static final Set<LoanAction> ASSESSOR_ACTIONS = EnumSet.of(LoanAction.START_ASSESSMENT,
			LoanAction.APPROVE, LoanAction.DECLINE, LoanAction.SEND_CONTRACT, LoanAction.RECORD_SIGNATURE,
			LoanAction.RECORD_CONTRACT_NOT_SIGNED, LoanAction.PUT_ON_HOLD, LoanAction.RELEASE_HOLD,
			LoanAction.RECORD_SETTLEMENT);

	/**
	 * Who may perform each LP-2 role's actions: the second table in acceptance-criteria.md's "Access", written out
	 * again so the test doesn't trust {@link LoanWorkflow#role}.
	 */
	private static final Map<Set<LoanAction>, Set<UserRole>> MAY_PERFORM = Map.of(APPLICANT_ACTIONS,
			EnumSet.of(UserRole.LENDING_OFFICER), ASSESSOR_ACTIONS, EnumSet.of(UserRole.ASSESSOR, UserRole.MANAGER));

	@ParameterizedTest(name = "LP-4 P-2 {0} with roles {1}")
	@MethodSource("everyActionAndRoleSet")
	void performedExactlyWhenTheRolesCoverTheActionsRole(LoanAction action, Set<UserRole> roles) {
		LoanApplicationRepository repository = mock(LoanApplicationRepository.class);
		LoanStatusChangeRepository history = mock(LoanStatusChangeRepository.class);
		CurrentUser currentUser = mock(CurrentUser.class);
		given(currentUser.roles()).willReturn(roles);
		given(repository.findById(42L)).willReturn(Optional.empty());
		LoanApplicationService service = new LoanApplicationService(repository, history,
				new LoanWorkflow(List.of(), CLOCK), currentUser, Mappers.getMapper(LoanApplicationMapper.class), CLOCK, org.mockito.Mockito.mock(AuditLog.class), new LoanPortalProperties(ZoneOffset.UTC, new LoanPortalProperties.Approval(new BigDecimal("250000.00"))),
				org.mockito.Mockito.mock(FinancialDetailsService.class));
		String failure = action + " with roles " + roles;

		Throwable thrown = catchThrowable(() -> service.perform(42L, new ActionRequest(action)));

		if (covers(roles, action)) {
			assertThat(thrown).as(failure + ": should get past the role check to the lookup")
				.isInstanceOf(LoanApplicationNotFoundException.class);
			then(repository).should().findById(42L);
		}
		else {
			assertThat(thrown).as(failure + ": should be refused").isInstanceOf(ActionNotPermittedException.class);
			ActionNotPermittedException refused = (ActionNotPermittedException) thrown;
			assertThat(refused.getStatusCode().value()).as(failure + ": status").isEqualTo(403);
			assertThat(refused.getBody().getDetail()).as(failure + ": detail").contains(action.name());
			assertThat(refused.getBody().getProperties()).as(failure + ": property action")
				.extractingByKey("action")
				.hasToString(action.name());
			assertThat(mockingDetails(repository).getInvocations())
				.as(failure + ": the application repository is never called")
				.isEmpty();
			assertThat(mockingDetails(history).getInvocations())
				.as(failure + ": the history repository is never called")
				.isEmpty();
		}
	}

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

	/** Every API action against every subset of the four roles: 12 times 16 cases. */
	static Stream<Arguments> everyActionAndRoleSet() {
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
		return Stream.of(LoanAction.values())
			.flatMap(action -> sets.stream().map(set -> Arguments.of(action, set)));
	}

}
