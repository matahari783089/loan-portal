package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.ReasonCode;
import com.example.loanportal.loan.exception.ActionNotAllowedException;
import com.example.loanportal.loan.exception.ConditionsNotMetException;
import com.example.loanportal.loan.exception.InvalidActionInputException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static com.example.loanportal.loan.entity.LoanAction.APPROVE;
import static com.example.loanportal.loan.entity.LoanAction.DECLINE;
import static com.example.loanportal.loan.entity.LoanAction.EXPIRE;
import static com.example.loanportal.loan.entity.LoanAction.PUT_ON_HOLD;
import static com.example.loanportal.loan.entity.LoanAction.RECORD_CONTRACT_NOT_SIGNED;
import static com.example.loanportal.loan.entity.LoanAction.RECORD_SETTLEMENT;
import static com.example.loanportal.loan.entity.LoanAction.RECORD_SIGNATURE;
import static com.example.loanportal.loan.entity.LoanAction.REINSTATE;
import static com.example.loanportal.loan.entity.LoanAction.RELEASE_HOLD;
import static com.example.loanportal.loan.entity.LoanAction.SEND_CONTRACT;
import static com.example.loanportal.loan.entity.LoanAction.START_ASSESSMENT;
import static com.example.loanportal.loan.entity.LoanAction.SUBMIT;
import static com.example.loanportal.loan.entity.LoanAction.WITHDRAW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Service-level test cases from {@code docs/specs/LP-2-assessment-workflow/test-cases.md}. {@link LoanWorkflow} only
 * decides; storing the change and its history is task 2, and the HTTP answers are task 3. Today is 15 Dec 2026, and a
 * contract, where one was sent, was sent on 10 Dec (W-1).
 */
class LoanWorkflowTest {

	static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

	static final LocalDate CONTRACT_SENT_ON = LocalDate.of(2026, 12, 10);

	private final LoanWorkflow workflow = workflowWith();

	// ---- Moving an application (AC-5 to AC-17) ----

	@Test
	@DisplayName("LP-2 TC-5.1 SUBMIT moves a Draft to Submitted")
	void submit() {
		assertChange(this.workflow.decide(state(LoanStatus.DRAFT), request(SUBMIT)), LoanStatus.DRAFT,
				LoanStatus.SUBMITTED, ActorRole.APPLICANT);
	}

	@Test
	@DisplayName("LP-2 TC-6.1 START_ASSESSMENT moves a Submitted application to In assessment")
	void startAssessment() {
		assertChange(this.workflow.decide(state(LoanStatus.SUBMITTED), request(START_ASSESSMENT)),
				LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT, ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-7.1 APPROVE with no conditions moves an application in assessment to Credit approved")
	void approveWithoutConditions() {
		assertChange(this.workflow.decide(state(LoanStatus.IN_ASSESSMENT), request(APPROVE)),
				LoanStatus.IN_ASSESSMENT, LoanStatus.CREDIT_APPROVED, ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-7.2 APPROVE with a condition that is met moves the application to Credit approved")
	void approveWithMetCondition() {
		LoanWorkflow withCondition = workflowWith(new TestCondition(APPROVE, "credit check", true));

		assertChange(withCondition.decide(state(LoanStatus.IN_ASSESSMENT), request(APPROVE)),
				LoanStatus.IN_ASSESSMENT, LoanStatus.CREDIT_APPROVED, ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-8.1 APPROVE with two unmet conditions is rejected, naming both and why")
	void approveWithUnmetConditions() {
		LoanWorkflow withConditions = workflowWith(new TestCondition(APPROVE, "credit check", false),
				new TestCondition(APPROVE, "affordability", false), new TestCondition(DECLINE, "unrelated", false));

		assertThatThrownBy(() -> withConditions.decide(state(LoanStatus.IN_ASSESSMENT), request(APPROVE)))
			.isInstanceOfSatisfying(ConditionsNotMetException.class, ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(409);
				assertThat(ex.getBody().getDetail()).contains("APPROVE")
					.contains("credit check: test condition not met")
					.contains("affordability: test condition not met")
					.doesNotContain("unrelated");
			});
	}

	@Test
	@DisplayName("LP-2 TC-9.1 DECLINE with a reason moves an application in assessment to Declined")
	void decline() {
		assertChange(
				this.workflow.decide(state(LoanStatus.IN_ASSESSMENT),
						request(DECLINE, ReasonCode.CREDIT_HISTORY, null)),
				LoanStatus.IN_ASSESSMENT, LoanStatus.DECLINED, ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-10.1 SEND_CONTRACT moves a Credit approved application to Contract sent")
	void sendContract() {
		assertChange(this.workflow.decide(state(LoanStatus.CREDIT_APPROVED), request(SEND_CONTRACT)),
				LoanStatus.CREDIT_APPROVED, LoanStatus.CONTRACT_SENT, ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-11.1 RECORD_SIGNATURE with its evidence moves the application to Contract signed")
	void recordSignature() {
		assertChange(this.workflow.decide(contractSent(), signature(LocalDate.of(2026, 12, 12), "CT-1001")),
				LoanStatus.CONTRACT_SENT, LoanStatus.CONTRACT_SIGNED, ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-12.1 RECORD_CONTRACT_NOT_SIGNED moves the application back to Credit approved")
	void recordContractNotSigned() {
		assertChange(
				this.workflow.decide(contractSent(),
						request(RECORD_CONTRACT_NOT_SIGNED, ReasonCode.BORROWER_DECLINED, null)),
				LoanStatus.CONTRACT_SENT, LoanStatus.CREDIT_APPROVED, ActorRole.ASSESSOR);
	}

	@ParameterizedTest(name = "LP-2 TC-13.1 PUT_ON_HOLD from {0}")
	@EnumSource(names = { "SUBMITTED", "IN_ASSESSMENT", "CREDIT_APPROVED", "CONTRACT_SENT", "CONTRACT_SIGNED" })
	void putOnHold(LoanStatus status) {
		assertChange(this.workflow.decide(state(status), request(PUT_ON_HOLD, ReasonCode.FRAUD_REVIEW, null)), status,
				LoanStatus.ON_HOLD, ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-13.2 PUT_ON_HOLD on a Draft is not allowed")
	void putDraftOnHold() {
		assertThatThrownBy(
				() -> this.workflow.decide(state(LoanStatus.DRAFT), request(PUT_ON_HOLD, ReasonCode.FRAUD_REVIEW, null)))
			.isInstanceOf(ActionNotAllowedException.class);
	}

	@ParameterizedTest(name = "LP-2 TC-14.1 RELEASE_HOLD returns to {0}")
	@EnumSource(names = { "SUBMITTED", "IN_ASSESSMENT", "CREDIT_APPROVED", "CONTRACT_SENT", "CONTRACT_SIGNED" })
	void releaseHold(LoanStatus before) {
		WorkflowState onHold = new WorkflowState(application(LoanStatus.ON_HOLD), PUT_ON_HOLD, before,
				CONTRACT_SENT_ON, false);

		assertChange(this.workflow.decide(onHold, request(RELEASE_HOLD)), LoanStatus.ON_HOLD, before,
				ActorRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-2 TC-14.2 On hold, only RELEASE_HOLD and WITHDRAW are available")
	void onlyReleaseOrWithdrawOnHold() {
		WorkflowState onHold = new WorkflowState(application(LoanStatus.ON_HOLD), PUT_ON_HOLD,
				LoanStatus.IN_ASSESSMENT, null, false);

		assertThatThrownBy(() -> this.workflow.decide(onHold, request(APPROVE)))
			.isInstanceOfSatisfying(ActionNotAllowedException.class,
					ex -> assertThat(ex.getBody().getDetail()).endsWith("available actions: RELEASE_HOLD, WITHDRAW"));
	}

	@Test
	@DisplayName("LP-2 TC-15.1 RECORD_SETTLEMENT moves a Contract signed application to Settled")
	void recordSettlement() {
		assertChange(this.workflow.decide(state(LoanStatus.CONTRACT_SIGNED), request(RECORD_SETTLEMENT)),
				LoanStatus.CONTRACT_SIGNED, LoanStatus.SETTLED, ActorRole.ASSESSOR);
	}

	@ParameterizedTest(name = "LP-2 TC-16.1 WITHDRAW with no reason from {0}")
	@EnumSource(names = { "SETTLED", "DECLINED", "WITHDRAWN", "EXPIRED" }, mode = EnumSource.Mode.EXCLUDE)
	void withdraw(LoanStatus status) {
		WorkflowState state = (status == LoanStatus.ON_HOLD) ? new WorkflowState(application(status), PUT_ON_HOLD,
				LoanStatus.IN_ASSESSMENT, null, false) : state(status);

		assertChange(this.workflow.decide(state, request(WITHDRAW)), status, LoanStatus.WITHDRAWN,
				ActorRole.APPLICANT);
	}

	@Test
	@DisplayName("LP-2 TC-16.2 WITHDRAW with a reason code moves a Draft to Withdrawn")
	void withdrawWithReason() {
		assertChange(this.workflow.decide(state(LoanStatus.DRAFT), request(WITHDRAW, ReasonCode.ANOTHER_LENDER, null)),
				LoanStatus.DRAFT, LoanStatus.WITHDRAWN, ActorRole.APPLICANT);
	}

	@Test
	@DisplayName("LP-2 TC-17.1 REINSTATE expires a Withdrawn application that was submitted; the caller makes the Draft")
	void reinstate() {
		assertChange(this.workflow.decide(withdrawn(true), request(REINSTATE)), LoanStatus.WITHDRAWN,
				LoanStatus.EXPIRED, ActorRole.APPLICANT);
	}

	@Test
	@DisplayName("LP-2 TC-17.2 REINSTATE of a Declined application is not allowed")
	void reinstateDeclined() {
		WorkflowState declined = new WorkflowState(application(LoanStatus.DECLINED), DECLINE, null, null, true);

		assertThatThrownBy(() -> this.workflow.decide(declined, request(REINSTATE)))
			.isInstanceOf(ActionNotAllowedException.class);
	}

	@Test
	@DisplayName("LP-2 TC-17.3 REINSTATE of an application the expiry job expired is not allowed")
	void reinstateExpired() {
		WorkflowState expired = new WorkflowState(application(LoanStatus.EXPIRED), EXPIRE, null, null, true);

		assertThatThrownBy(() -> this.workflow.decide(expired, request(REINSTATE)))
			.isInstanceOf(ActionNotAllowedException.class);
	}

	// ---- Rules for every action (AC-18 to AC-24) ----

	@Test
	@DisplayName("LP-2 TC-18.1 A disallowed action is rejected, naming the action, status and available actions")
	void actionNotAllowed() {
		assertThatThrownBy(() -> this.workflow.decide(state(LoanStatus.DRAFT), request(APPROVE)))
			.isInstanceOfSatisfying(ActionNotAllowedException.class, ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(409);
				assertThat(ex.getBody().getDetail())
					.isEqualTo("APPROVE is not allowed for a DRAFT application; available actions: SUBMIT, WITHDRAW");
			});
	}

	@Test
	@DisplayName("LP-2 TC-18.2 APPROVE after the contract wasn't signed is not a repeat, so it is rejected")
	void approveAfterContractNotSignedIsNotARepeat() {
		WorkflowState state = new WorkflowState(application(LoanStatus.CREDIT_APPROVED), RECORD_CONTRACT_NOT_SIGNED,
				null, CONTRACT_SENT_ON, false);

		assertThatThrownBy(() -> this.workflow.decide(state, request(APPROVE)))
			.isInstanceOf(ActionNotAllowedException.class);
	}

	@Test
	@DisplayName("LP-2 TC-19.1 APPROVE repeated on a Credit approved application changes nothing (W-6)")
	void repeatedApprove() {
		WorkflowState approved = new WorkflowState(application(LoanStatus.CREDIT_APPROVED), APPROVE, null, null,
				false);

		assertRepeat(this.workflow.decide(approved, request(APPROVE)), LoanStatus.CREDIT_APPROVED);
	}

	@Test
	@DisplayName("LP-2 TC-19.2 WITHDRAW repeated on a Withdrawn application changes nothing")
	void repeatedWithdraw() {
		assertRepeat(this.workflow.decide(withdrawn(false), request(WITHDRAW)), LoanStatus.WITHDRAWN);
	}

	@Test
	@DisplayName("LP-2 TC-19.3 REINSTATE repeated on the application it expired changes nothing")
	void repeatedReinstate() {
		WorkflowState reinstated = new WorkflowState(application(LoanStatus.EXPIRED), REINSTATE, null, null, true);

		assertRepeat(this.workflow.decide(reinstated, request(REINSTATE)), LoanStatus.EXPIRED);
	}

	@ParameterizedTest(name = "LP-2 TC-20.1 no action changes a {0} application")
	@EnumSource(names = { "SETTLED", "DECLINED", "EXPIRED" })
	void finalStatusNeverChanges(LoanStatus status) {
		LoanAction madeIt = switch (status) {
			case SETTLED -> RECORD_SETTLEMENT;
			case DECLINED -> DECLINE;
			default -> EXPIRE;
		};
		WorkflowState state = new WorkflowState(application(status), madeIt, null, CONTRACT_SENT_ON, false);
		for (LoanAction action : LoanAction.values()) {
			if (action == madeIt) {
				assertRepeat(this.workflow.decide(state, validRequest(action)), status);
			}
			else {
				assertThatThrownBy(() -> this.workflow.decide(state, validRequest(action))).as(action.name())
					.isInstanceOf(ActionNotAllowedException.class);
			}
		}
	}

	@Test
	@DisplayName("LP-2 TC-22.1 A Draft lists SUBMIT and WITHDRAW with their roles and reason codes")
	void draftOptions() {
		assertThat(this.workflow.options(state(LoanStatus.DRAFT))).containsExactly(
				new ActionOption(SUBMIT, ActorRole.APPLICANT, List.of(), false, List.of(), true),
				new ActionOption(WITHDRAW, ActorRole.APPLICANT, List.of(ReasonCode.NO_LONGER_NEEDED,
						ReasonCode.ANOTHER_LENDER, ReasonCode.CHANGED_CIRCUMSTANCES, ReasonCode.OTHER), false,
						List.of(), true));
	}

	@Test
	@DisplayName("LP-2 TC-22.2 An action with an unmet condition is listed as not available, with the condition and why")
	void optionWithUnmetCondition() {
		LoanWorkflow withCondition = workflowWith(new TestCondition(APPROVE, "credit check", false));

		List<ActionOption> options = withCondition.options(state(LoanStatus.IN_ASSESSMENT));

		assertThat(options).extracting(ActionOption::action)
			.containsExactly(APPROVE, DECLINE, PUT_ON_HOLD, WITHDRAW);
		assertThat(options.getFirst().available()).isFalse();
		assertThat(options.getFirst().conditions())
			.containsExactly(ConditionResult.notMet("credit check", "test condition not met"));
		assertThat(options.get(1).available()).isTrue();
		assertThat(options.get(1).reasonRequired()).isTrue();
	}

	@Test
	@DisplayName("LP-2 TC-22.3 A Settled application lists no actions")
	void settledOptions() {
		WorkflowState settled = new WorkflowState(application(LoanStatus.SETTLED), RECORD_SETTLEMENT, null,
				CONTRACT_SENT_ON, false);

		assertThat(this.workflow.options(settled)).isEmpty();
	}

	@Test
	@DisplayName("LP-2 TC-23.1 DECLINE without a reason code is rejected, naming reasonCode")
	void declineWithoutReason() {
		assertInvalid(state(LoanStatus.IN_ASSESSMENT), request(DECLINE), "reasonCode",
				"Invalid action: reasonCode is required for DECLINE");
	}

	@Test
	@DisplayName("LP-2 TC-23.2 DECLINE with a code it doesn't accept is rejected, naming the codes it accepts")
	void declineWithWrongCode() {
		assertInvalid(state(LoanStatus.IN_ASSESSMENT), request(DECLINE, ReasonCode.BORROWER_DECLINED, null),
				"reasonCode", "Invalid action: reasonCode must be one of CREDIT_HISTORY, AFFORDABILITY, SECURITY_VALUE, "
						+ "LENDING_POLICY, INCOMPLETE_INFORMATION, OTHER for DECLINE");
	}

	@Test
	@DisplayName("LP-2 TC-23.3 DECLINE with OTHER and no text is rejected, naming reasonText")
	void otherWithoutText() {
		assertInvalid(state(LoanStatus.IN_ASSESSMENT), request(DECLINE, ReasonCode.OTHER, " "), "reasonText",
				"Invalid action: reasonText is required when reasonCode is OTHER");
	}

	@Test
	@DisplayName("LP-2 TC-23.4 DECLINE with 501 characters of text is rejected, naming the 500 limit")
	void textTooLong() {
		assertInvalid(state(LoanStatus.IN_ASSESSMENT), request(DECLINE, ReasonCode.AFFORDABILITY, "x".repeat(501)),
				"reasonText", "Invalid action: reasonText must be at most 500 characters");
		// 500 is still allowed.
		assertThat(this.workflow
			.decide(state(LoanStatus.IN_ASSESSMENT), request(DECLINE, ReasonCode.AFFORDABILITY, "x".repeat(500)))
			.kind()).isEqualTo(WorkflowDecision.Kind.CHANGE);
	}

	@Test
	@DisplayName("LP-2 TC-23.5 SUBMIT with a reason code is rejected, naming reasonCode")
	void submitWithReason() {
		assertInvalid(state(LoanStatus.DRAFT), request(SUBMIT, ReasonCode.OTHER, "why"), "reasonCode",
				"Invalid action: reasonCode is not accepted for SUBMIT");
	}

	@Test
	@DisplayName("LP-2 TC-24.1 RECORD_SIGNATURE without a document reference is rejected, naming documentReference")
	void signatureWithoutReference() {
		assertInvalid(contractSent(), signature(LocalDate.of(2026, 12, 12), null), "documentReference",
				"Invalid action: documentReference is required for RECORD_SIGNATURE");
	}

	@Test
	@DisplayName("LP-2 TC-24.2 RECORD_SIGNATURE dated tomorrow is rejected as in the future")
	void signatureInTheFuture() {
		assertInvalid(contractSent(), signature(LocalDate.of(2026, 12, 16), "CT-1001"), "signedOn",
				"Invalid action: signedOn must not be in the future");
		// Today is allowed.
		assertThat(this.workflow.decide(contractSent(), signature(LocalDate.of(2026, 12, 15), "CT-1001")).kind())
			.isEqualTo(WorkflowDecision.Kind.CHANGE);
	}

	@Test
	@DisplayName("LP-2 TC-24.3 RECORD_SIGNATURE dated before the contract was sent is rejected")
	void signatureBeforeContractSent() {
		assertInvalid(contractSent(), signature(LocalDate.of(2026, 12, 9), "CT-1001"), "signedOn",
				"Invalid action: signedOn must not be before the contract was sent on 2026-12-10");
	}

	@Test
	@DisplayName("LP-2 TC-38.2 A signature dated today is accepted before 11:00 Sydney time, while UTC is still yesterday")
	void signatureDatedTodayInSydneyBeforeElevenIsAccepted() {
		// 22 Dec 09:30 in Sydney is 21 Dec 22:30 UTC (INC-37).
		Clock sydney = Clock.fixed(Instant.parse("2026-12-21T22:30:00Z"), ZoneId.of("Australia/Sydney"));
		WorkflowState sentOn21Dec = new WorkflowState(application(LoanStatus.CONTRACT_SENT), SEND_CONTRACT, null,
				LocalDate.of(2026, 12, 21), false);

		WorkflowDecision decision = new LoanWorkflow(List.of(), sydney).decide(sentOn21Dec,
				signature(LocalDate.of(2026, 12, 22), "CT-1001"));

		assertThat(decision.kind()).isEqualTo(WorkflowDecision.Kind.CHANGE);
		assertThat(decision.to()).isEqualTo(LoanStatus.CONTRACT_SIGNED);
	}

	@Test
	@DisplayName("LP-2 TC-24.4 APPROVE with a signing date is rejected, naming signedOn")
	void approveWithSignedOn() {
		assertInvalid(state(LoanStatus.IN_ASSESSMENT),
				new ActionRequest(APPROVE, null, null, LocalDate.of(2026, 12, 12), null), "signedOn",
				"Invalid action: signedOn is not accepted for APPROVE");
	}

	// ---- Expiring and reinstating (AC-28, AC-30); the expiry job itself is task 2b ----

	@Test
	@DisplayName("LP-2 TC-28.4 EXPIRE moves a Draft to Expired with the System role, and is never listed for users")
	void expireDraft() {
		assertChange(this.workflow.decide(state(LoanStatus.DRAFT), request(EXPIRE)), LoanStatus.DRAFT,
				LoanStatus.EXPIRED, ActorRole.SYSTEM);
		assertThat(this.workflow.options(state(LoanStatus.DRAFT))).extracting(ActionOption::action)
			.doesNotContain(EXPIRE);
	}

	@Test
	@DisplayName("LP-2 TC-28.7 EXPIRE moves a Withdrawn application to Expired with the System role, and is never listed")
	void expireWithdrawn() {
		assertChange(this.workflow.decide(withdrawn(true), request(EXPIRE)), LoanStatus.WITHDRAWN, LoanStatus.EXPIRED,
				ActorRole.SYSTEM);
		assertThat(this.workflow.options(withdrawn(true))).extracting(ActionOption::action).doesNotContain(EXPIRE);
	}

	@Test
	@DisplayName("LP-2 TC-30.1 REINSTATE of an application that was never submitted is rejected, naming the condition")
	void reinstateNeverSubmitted() {
		assertThatThrownBy(() -> this.workflow.decide(withdrawn(false), request(REINSTATE)))
			.isInstanceOfSatisfying(ConditionsNotMetException.class, ex -> assertThat(ex.getBody().getDetail())
				.isEqualTo("REINSTATE needs every condition met: "
						+ "submitted before it was withdrawn: it was never submitted"));
	}

	@Test
	@DisplayName("LP-2 TC-30.2 A Withdrawn application that was never submitted lists REINSTATE as not available, and why")
	void reinstateNeverSubmittedOptions() {
		assertThat(this.workflow.options(withdrawn(false))).containsExactly(new ActionOption(REINSTATE,
				ActorRole.APPLICANT, List.of(), false,
				List.of(ConditionResult.notMet("submitted before it was withdrawn", "it was never submitted")), false));
	}

	// ---- Helpers ----

	static LoanWorkflow workflowWith(ActionCondition... conditions) {
		return new LoanWorkflow(List.of(conditions), Clock.fixed(NOW, ZoneOffset.UTC));
	}

	static LoanApplication application(LoanStatus status) {
		return new LoanApplication("Ada King", "ada@example.com", new BigDecimal("15000.00"), 36, status, NOW);
	}

	/** An application that reached its status by some other action, so no action is a repeat. */
	static WorkflowState state(LoanStatus status) {
		return new WorkflowState(application(status), null, null, null, false);
	}

	static WorkflowState contractSent() {
		return new WorkflowState(application(LoanStatus.CONTRACT_SENT), SEND_CONTRACT, null, CONTRACT_SENT_ON, false);
	}

	static WorkflowState withdrawn(boolean submitted) {
		return new WorkflowState(application(LoanStatus.WITHDRAWN), WITHDRAW, null, null, submitted);
	}

	static ActionRequest request(LoanAction action) {
		return new ActionRequest(action, null, null, null, null);
	}

	static ActionRequest request(LoanAction action, ReasonCode code, String text) {
		return new ActionRequest(action, code, text, null, null);
	}

	static ActionRequest signature(LocalDate signedOn, String documentReference) {
		return new ActionRequest(RECORD_SIGNATURE, null, null, signedOn, documentReference);
	}

	/** A request that passes the input rules for the action, so only the status and conditions decide. */
	static ActionRequest validRequest(LoanAction action) {
		return switch (action) {
			case DECLINE -> request(action, ReasonCode.AFFORDABILITY, null);
			case RECORD_CONTRACT_NOT_SIGNED -> request(action, ReasonCode.CONTRACT_EXPIRED, null);
			case PUT_ON_HOLD -> request(action, ReasonCode.AWAITING_DOCUMENTS, null);
			case RECORD_SIGNATURE -> signature(NOW.atZone(ZoneOffset.UTC).toLocalDate(), "CT-1001");
			default -> request(action);
		};
	}

	private void assertInvalid(WorkflowState state, ActionRequest request, String field, String detail) {
		assertThatThrownBy(() -> this.workflow.decide(state, request))
			.isInstanceOfSatisfying(InvalidActionInputException.class, ex -> {
				assertThat(ex.getStatusCode().value()).isEqualTo(400);
				assertThat(ex.field()).isEqualTo(field);
				assertThat(ex.getBody().getDetail()).isEqualTo(detail);
			});
	}

	private static void assertChange(WorkflowDecision decision, LoanStatus from, LoanStatus to, ActorRole role) {
		assertThat(decision.kind()).isEqualTo(WorkflowDecision.Kind.CHANGE);
		assertThat(decision.from()).isEqualTo(from);
		assertThat(decision.to()).isEqualTo(to);
		assertThat(decision.role()).isEqualTo(role);
	}

	private static void assertRepeat(WorkflowDecision decision, LoanStatus status) {
		assertThat(decision.kind()).isEqualTo(WorkflowDecision.Kind.REPEAT);
		assertThat(decision.from()).isEqualTo(status);
		assertThat(decision.to()).isEqualTo(status);
	}

	/** A condition whose result the test sets. */
	record TestCondition(LoanAction action, String name, boolean met) implements ActionCondition {

		@Override
		public ConditionResult evaluate(LoanApplication application) {
			return this.met ? ConditionResult.met(this.name)
					: ConditionResult.notMet(this.name, "test condition not met");
		}

	}

}
