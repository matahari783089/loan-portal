package com.example.loanportal.loan.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SequencedMap;
import java.util.Set;
import java.util.stream.Collectors;

import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.ReasonCode;
import com.example.loanportal.loan.exception.ActionNotAllowedException;
import com.example.loanportal.loan.exception.ConditionsNotMetException;
import com.example.loanportal.loan.exception.InvalidActionInputException;
import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Component;

import static com.example.loanportal.loan.entity.LoanAction.REINSTATE;
import static com.example.loanportal.loan.entity.LoanAction.RECORD_SIGNATURE;
import static com.example.loanportal.loan.entity.LoanAction.RELEASE_HOLD;
import static com.example.loanportal.loan.entity.LoanStatus.CONTRACT_SENT;
import static com.example.loanportal.loan.entity.LoanStatus.CONTRACT_SIGNED;
import static com.example.loanportal.loan.entity.LoanStatus.CREDIT_APPROVED;
import static com.example.loanportal.loan.entity.LoanStatus.IN_ASSESSMENT;
import static com.example.loanportal.loan.entity.LoanStatus.SUBMITTED;

/**
 * The LP-2 assessment workflow: which actions each status allows, where they lead, and what each needs (D-1). It only
 * decides; the caller stores the change and its history. Performing an action, listing the available actions and
 * rejecting an action all read the one transition table below.
 * <p>
 * An action is decided in this order: its input (400), a repeat of the latest change (200, nothing changes, D-4), the
 * transition table (409), then its conditions (409, D-6).
 */
@Component
public class LoanWorkflow {

	static final int MAX_REASON_TEXT = 500;

	static final int MAX_DOCUMENT_REFERENCE = 100;

	/** The built-in condition of {@code REINSTATE} (D-8, AC-30). */
	static final String SUBMITTED_BEFORE_WITHDRAWAL = "submitted before it was withdrawn";

	private static final Set<LoanStatus> HOLDABLE = EnumSet.of(SUBMITTED, IN_ASSESSMENT, CREDIT_APPROVED,
			CONTRACT_SENT, CONTRACT_SIGNED);

	private static final Map<LoanAction, Rule> RULES = rules();

	private final List<ActionCondition> conditions;

	private final Clock clock;

	public LoanWorkflow(List<ActionCondition> conditions, Clock clock) {
		this.conditions = List.copyOf(conditions);
		this.clock = clock;
	}

	/** The action's LP-2 role, which decides who may ask for it (LP-4 D-6). */
	public ActorRole role(LoanAction action) {
		return RULES.get(action).role();
	}

	/**
	 * Decides what an action does to an application, or rejects it.
	 * @throws InvalidActionInputException if a field breaks a rule of the action (400)
	 * @throws ActionNotAllowedException if the current status doesn't allow the action (409)
	 * @throws ConditionsNotMetException if any of the action's conditions isn't met (409)
	 */
	public WorkflowDecision decide(WorkflowState state, ActionRequest request) {
		LoanAction action = request.action();
		if (action == null) {
			throw new InvalidActionInputException("action", "is required");
		}
		Rule rule = RULES.get(action);
		checkInput(action, rule, request, state);
		LoanStatus status = state.status();
		if (isRepeat(action, state)) {
			return new WorkflowDecision(WorkflowDecision.Kind.REPEAT, action, status, status, rule.role());
		}
		if (!rule.from().contains(status)) {
			throw new ActionNotAllowedException(action, status, allowedFrom(status));
		}
		SequencedMap<String, String> unmet = new LinkedHashMap<>();
		for (ConditionResult result : evaluate(action, state)) {
			if (!result.met()) {
				unmet.put(result.name(), String.valueOf(result.reason()));
			}
		}
		if (!unmet.isEmpty()) {
			throw new ConditionsNotMetException(action, unmet);
		}
		return new WorkflowDecision(WorkflowDecision.Kind.CHANGE, action, status, target(action, rule, state),
				rule.role());
	}

	/**
	 * Every action users can ask for that the current status allows, in {@link LoanAction} order, with its conditions
	 * evaluated (AC-22). Internal actions ({@code EXPIRE}) are left out.
	 */
	public List<ActionOption> options(WorkflowState state) {
		List<ActionOption> options = new ArrayList<>();
		for (LoanAction action : allowedFrom(state.status())) {
			Rule rule = RULES.get(action);
			List<ConditionResult> results = evaluate(action, state);
			boolean available = results.stream().allMatch(ConditionResult::met);
			options.add(new ActionOption(action, rule.role(), rule.codes(), rule.reason() == Reason.REQUIRED, results,
					available));
		}
		return options;
	}

	/**
	 * A repeat is the action that made the latest change, done again; no action leads back to a status it starts from,
	 * so it can't be a second, real change.
	 */
	private static boolean isRepeat(LoanAction action, WorkflowState state) {
		return action == state.lastAction();
	}

	private static LoanStatus target(LoanAction action, Rule rule, WorkflowState state) {
		if (action != RELEASE_HOLD) {
			return rule.to();
		}
		LoanStatus beforeHold = state.statusBeforeHold();
		if (beforeHold == null) {
			throw new IllegalStateException("Application " + state.application().getId()
					+ " is on hold, but its history has no status before the hold");
		}
		return beforeHold;
	}

	/** The actions users can ask for from a status; internal ones are left out. */
	private static List<LoanAction> allowedFrom(LoanStatus status) {
		return RULES.entrySet()
			.stream()
			.filter(entry -> !entry.getValue().internal() && entry.getValue().from().contains(status))
			.map(Map.Entry::getKey)
			.toList();
	}

	/** The action's conditions: the built-in one of {@code REINSTATE}, then the {@link ActionCondition} beans. */
	private List<ConditionResult> evaluate(LoanAction action, WorkflowState state) {
		List<ConditionResult> results = new ArrayList<>();
		if (action == REINSTATE) {
			results.add(state.submitted() ? ConditionResult.met(SUBMITTED_BEFORE_WITHDRAWAL)
					: ConditionResult.notMet(SUBMITTED_BEFORE_WITHDRAWAL, "it was never submitted"));
		}
		this.conditions.stream()
			.filter(condition -> condition.action() == action)
			.map(condition -> condition.evaluate(state.application()))
			.forEach(results::add);
		return results;
	}

	/** The input rules that depend on the action (AC-23, AC-24, D-12, D-13). */
	private void checkInput(LoanAction action, Rule rule, ActionRequest request, WorkflowState state) {
		ReasonCode code = request.reasonCode();
		if (code != null && rule.reason() == Reason.NONE) {
			throw invalid("reasonCode", "is not accepted for " + action);
		}
		if (code == null && rule.reason() == Reason.REQUIRED) {
			throw invalid("reasonCode", "is required for " + action);
		}
		if (code != null && !rule.codes().contains(code)) {
			throw invalid("reasonCode", "must be one of "
					+ rule.codes().stream().map(ReasonCode::name).collect(Collectors.joining(", ")) + " for " + action);
		}
		String text = request.reasonText();
		if (code == ReasonCode.OTHER && (text == null || text.isBlank())) {
			throw invalid("reasonText", "is required when reasonCode is OTHER");
		}
		if (text != null && text.length() > MAX_REASON_TEXT) {
			throw invalid("reasonText", "must be at most " + MAX_REASON_TEXT + " characters");
		}
		LocalDate signedOn = request.signedOn();
		String documentReference = request.documentReference();
		if (action != RECORD_SIGNATURE) {
			if (signedOn != null) {
				throw invalid("signedOn", "is not accepted for " + action);
			}
			if (documentReference != null) {
				throw invalid("documentReference", "is not accepted for " + action);
			}
			return;
		}
		if (signedOn == null) {
			throw invalid("signedOn", "is required for " + action);
		}
		if (documentReference == null || documentReference.isBlank()) {
			throw invalid("documentReference", "is required for " + action);
		}
		if (documentReference.length() > MAX_DOCUMENT_REFERENCE) {
			throw invalid("documentReference", "must be at most " + MAX_DOCUMENT_REFERENCE + " characters");
		}
		if (signedOn.isAfter(LocalDate.now(this.clock))) {
			throw invalid("signedOn", "must not be in the future");
		}
		LocalDate contractSentOn = state.contractSentOn();
		if (contractSentOn != null && signedOn.isBefore(contractSentOn)) {
			throw invalid("signedOn", "must not be before the contract was sent on " + contractSentOn);
		}
	}

	private static InvalidActionInputException invalid(String field, String rule) {
		return new InvalidActionInputException(field, rule);
	}

	/** The transition table: the "Actions" table in the acceptance criteria, with the reason codes from D-12. */
	private static Map<LoanAction, Rule> rules() {
		Map<LoanAction, Rule> rules = new EnumMap<>(LoanAction.class);
		rules.put(LoanAction.SUBMIT, Rule.of(EnumSet.of(LoanStatus.DRAFT), SUBMITTED, ActorRole.APPLICANT));
		rules.put(LoanAction.START_ASSESSMENT, Rule.of(EnumSet.of(SUBMITTED), IN_ASSESSMENT, ActorRole.ASSESSOR));
		rules.put(LoanAction.APPROVE, Rule.of(EnumSet.of(IN_ASSESSMENT), CREDIT_APPROVED, ActorRole.ASSESSOR));
		rules.put(LoanAction.DECLINE,
				new Rule(EnumSet.of(IN_ASSESSMENT), LoanStatus.DECLINED, ActorRole.ASSESSOR, Reason.REQUIRED,
						List.of(ReasonCode.CREDIT_HISTORY, ReasonCode.AFFORDABILITY, ReasonCode.SECURITY_VALUE,
								ReasonCode.LENDING_POLICY, ReasonCode.INCOMPLETE_INFORMATION, ReasonCode.OTHER),
						false));
		rules.put(LoanAction.SEND_CONTRACT, Rule.of(EnumSet.of(CREDIT_APPROVED), CONTRACT_SENT, ActorRole.ASSESSOR));
		rules.put(RECORD_SIGNATURE, Rule.of(EnumSet.of(CONTRACT_SENT), CONTRACT_SIGNED, ActorRole.ASSESSOR));
		rules.put(LoanAction.RECORD_CONTRACT_NOT_SIGNED,
				new Rule(EnumSet.of(CONTRACT_SENT), CREDIT_APPROVED, ActorRole.ASSESSOR, Reason.REQUIRED,
						List.of(ReasonCode.BORROWER_DECLINED, ReasonCode.CONTRACT_EXPIRED, ReasonCode.OTHER), false));
		rules.put(LoanAction.PUT_ON_HOLD,
				new Rule(HOLDABLE, LoanStatus.ON_HOLD, ActorRole.ASSESSOR, Reason.REQUIRED,
						List.of(ReasonCode.FRAUD_REVIEW, ReasonCode.AWAITING_DOCUMENTS, ReasonCode.APPLICANT_REQUEST,
								ReasonCode.HOST_BOOKING_FAILED, ReasonCode.OTHER),
						false));
		// RELEASE_HOLD returns to the status before the hold; its "to" is decided per application.
		rules.put(RELEASE_HOLD, Rule.of(EnumSet.of(LoanStatus.ON_HOLD), null, ActorRole.ASSESSOR));
		rules.put(LoanAction.RECORD_SETTLEMENT,
				Rule.of(EnumSet.of(CONTRACT_SIGNED), LoanStatus.SETTLED, ActorRole.ASSESSOR));
		Set<LoanStatus> withdrawable = EnumSet.of(LoanStatus.DRAFT, LoanStatus.ON_HOLD);
		withdrawable.addAll(HOLDABLE);
		rules.put(LoanAction.WITHDRAW,
				new Rule(withdrawable, LoanStatus.WITHDRAWN, ActorRole.APPLICANT, Reason.OPTIONAL,
						List.of(ReasonCode.NO_LONGER_NEEDED, ReasonCode.ANOTHER_LENDER,
								ReasonCode.CHANGED_CIRCUMSTANCES, ReasonCode.OTHER),
						false));
		// REINSTATE expires the original; the caller also makes a new Draft with its details (D-8).
		rules.put(REINSTATE, Rule.of(EnumSet.of(LoanStatus.WITHDRAWN), LoanStatus.EXPIRED, ActorRole.APPLICANT));
		// Only the daily expiry job does EXPIRE (D-16).
		rules.put(LoanAction.EXPIRE, new Rule(EnumSet.of(LoanStatus.DRAFT, LoanStatus.WITHDRAWN), LoanStatus.EXPIRED,
				ActorRole.SYSTEM, Reason.NONE, List.of(), true));
		if (rules.size() != LoanAction.values().length) {
			throw new IllegalStateException("Every LoanAction needs a rule");
		}
		return rules;
	}

	private enum Reason {

		NONE, OPTIONAL, REQUIRED

	}

	/**
	 * One row of the transition table.
	 * @param internal whether only the system itself does the action, so users can't ask for it or see it listed
	 */
	private record Rule(Set<LoanStatus> from, @Nullable LoanStatus to, ActorRole role, Reason reason,
			List<ReasonCode> codes, boolean internal) {

		static Rule of(Set<LoanStatus> from, @Nullable LoanStatus to, ActorRole role) {
			return new Rule(from, to, role, Reason.NONE, List.of(), false);
		}

	}

}
