package com.example.loanportal.loan.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.web.ErrorResponseException;

import static com.example.loanportal.loan.entity.LoanAction.APPROVE;
import static com.example.loanportal.loan.entity.LoanAction.EXPIRE;
import static com.example.loanportal.loan.entity.LoanAction.PUT_ON_HOLD;
import static com.example.loanportal.loan.entity.LoanAction.REINSTATE;
import static com.example.loanportal.loan.entity.LoanAction.RELEASE_HOLD;
import static com.example.loanportal.loan.entity.LoanAction.SEND_CONTRACT;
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

/**
 * Properties P-1 to P-6 from {@code docs/specs/LP-2-assessment-workflow/test-cases.md}. The workflow has a small,
 * finite set of states, so instead of random samples each property is checked in every reachable state, for every
 * action: the walk starts at a new Draft and follows every action that changes the state, until no new state appears.
 * A failure names the shortest sequence of actions that leads to it.
 * <p>
 * Each action is tried with a request that passes the input rules ({@link LoanWorkflowTest#validRequest}); invalid
 * input is covered by the TC-23 and TC-24 test cases. Each walk runs twice: with a condition on {@code APPROVE} that is
 * met, and with one that isn't.
 */
class LoanWorkflowPropertiesTest {

	/** The spec's action table (acceptance-criteria.md), written out again so the test doesn't trust LoanWorkflow's. */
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
			Map.entry(LoanAction.WITHDRAW, EnumSet.complementOf(EnumSet.of(SETTLED, DECLINED, WITHDRAWN, EXPIRED))),
			Map.entry(REINSTATE, EnumSet.of(WITHDRAWN)),
			Map.entry(EXPIRE, EnumSet.of(DRAFT, WITHDRAWN)));

	/** Where each action leads; RELEASE_HOLD returns to the status before the hold. */
	private static final Map<LoanAction, LoanStatus> TO = Map.ofEntries(Map.entry(LoanAction.SUBMIT, SUBMITTED),
			Map.entry(LoanAction.START_ASSESSMENT, IN_ASSESSMENT), Map.entry(APPROVE, CREDIT_APPROVED),
			Map.entry(LoanAction.DECLINE, DECLINED), Map.entry(SEND_CONTRACT, CONTRACT_SENT),
			Map.entry(LoanAction.RECORD_SIGNATURE, CONTRACT_SIGNED),
			Map.entry(LoanAction.RECORD_CONTRACT_NOT_SIGNED, CREDIT_APPROVED), Map.entry(PUT_ON_HOLD, ON_HOLD),
			Map.entry(LoanAction.RECORD_SETTLEMENT, SETTLED), Map.entry(LoanAction.WITHDRAW, WITHDRAWN),
			Map.entry(REINSTATE, EXPIRED), Map.entry(EXPIRE, EXPIRED));

	private static final Set<LoanStatus> FINAL = EnumSet.of(SETTLED, DECLINED, EXPIRED);

	@ParameterizedTest(name = "LP-2 P-1 every change follows the action table (APPROVE condition met: {0})")
	@ValueSource(booleans = { true, false })
	void everyChangeFollowsTheTable(boolean conditionMet) {
		checkEveryStep(conditionMet, step -> {
			LoanStatus status = step.node().state().status();
			if (step.isChange()) {
				step.check(FROM.get(step.action()).contains(status), "changed from a status the table doesn't allow");
				LoanStatus expected = (step.action() == RELEASE_HOLD) ? step.node().statusBeforeHold()
						: TO.get(step.action());
				step.check(step.decision().to() == expected, "went to " + step.decision().to() + ", not " + expected);
			}
			if (!FROM.get(step.action()).contains(status)) {
				step.check(!step.isChange(), "succeeded from a status the table doesn't allow");
			}
			if (step.isChange() && step.action() == REINSTATE) {
				// Found from the path itself, not from the state the walk keeps (AC-30).
				step.check(step.node().path().contains(LoanAction.SUBMIT.name()),
						"reinstated, but it was never submitted");
			}
		});
	}

	@ParameterizedTest(name = "LP-2 P-2 repeating the latest action changes nothing (APPROVE condition met: {0})")
	@ValueSource(booleans = { true, false })
	void repeatingTheLatestActionChangesNothing(boolean conditionMet) {
		LoanWorkflow workflow = workflow(conditionMet);
		checkEveryStep(conditionMet, step -> {
			if (step.isChange()) {
				Node next = step.node().after(step.decision());
				WorkflowDecision again = workflow.decide(next.state(), LoanWorkflowTest.validRequest(step.action()));
				step.check(again.kind() == WorkflowDecision.Kind.REPEAT, "doing it again was a " + again.kind());
				step.check(again.from() == next.state().status() && again.to() == next.state().status(),
						"doing it again moved the application");
			}
		});
	}

	@ParameterizedTest(name = "LP-2 P-3 no action changes a final status (APPROVE condition met: {0})")
	@ValueSource(booleans = { true, false })
	void finalStatusesNeverChange(boolean conditionMet) {
		checkEveryStep(conditionMet, step -> {
			if (FINAL.contains(step.node().state().status())) {
				step.check(!step.isChange(), "changed a final status to " + step.outcome());
			}
		});
	}

	@ParameterizedTest(name = "LP-2 P-4 each change starts from the current status (APPROVE condition met: {0})")
	@ValueSource(booleans = { true, false })
	void historyChainIsUnbroken(boolean conditionMet) {
		checkEveryStep(conditionMet, step -> {
			if (step.isChange() || step.isRepeat()) {
				step.check(step.decision().from() == step.node().state().status(),
						"the change starts from " + step.decision().from() + ", not the current status");
			}
		});
	}

	@ParameterizedTest(name = "LP-2 P-5 succeeds exactly when listed as available, or is a repeat (APPROVE condition met: {0})")
	@ValueSource(booleans = { true, false })
	void succeedsExactlyWhenAvailable(boolean conditionMet) {
		LoanWorkflow workflow = workflow(conditionMet);
		checkEveryStep(conditionMet, step -> {
			Node node = step.node();
			boolean expectedRepeat = step.action() == node.lastAction();
			step.check(step.isRepeat() == expectedRepeat, "repeat expected: " + expectedRepeat);
			if (step.action() == EXPIRE) {
				// Only the expiry job does EXPIRE: it is never offered to users.
				step.check(workflow.options(node.state()).stream().noneMatch(option -> option.action() == EXPIRE),
						"EXPIRE is listed");
			}
			else if (!expectedRepeat) {
				boolean listedAvailable = workflow.options(node.state())
					.stream()
					.anyMatch(option -> option.action() == step.action() && option.available());
				boolean succeeded = step.isChange();
				step.check(succeeded == listedAvailable,
						"succeeded: " + succeeded + ", but listed as available: " + listedAvailable);
			}
		});
	}

	@ParameterizedTest(name = "LP-2 P-6 releasing a hold returns to the status before it (APPROVE condition met: {0})")
	@ValueSource(booleans = { true, false })
	void releasingAHoldReturnsToTheStatusBeforeIt(boolean conditionMet) {
		checkEveryStep(conditionMet, step -> {
			if (step.isChange() && step.action() == RELEASE_HOLD) {
				// Found from the path itself, not from the state the walk keeps.
				LoanStatus beforeHold = step.node().statusWhenPutOnHold();
				step.check(step.decision().to() == beforeHold, "released to " + step.decision().to()
						+ ", but it was " + beforeHold + " when put on hold");
			}
		});
	}

	// ---- The walk ----

	private static LoanWorkflow workflow(boolean conditionMet) {
		return LoanWorkflowTest.workflowWith(new LoanWorkflowTest.TestCondition(APPROVE, "credit check", conditionMet));
	}

	/**
	 * Visits every reachable state, tries every action there, and hands each try to the property. Fails with every
	 * violation found, each with the shortest path that reaches it.
	 */
	private static void checkEveryStep(boolean conditionMet, Consumer<Step> property) {
		LoanWorkflow workflow = workflow(conditionMet);
		List<String> violations = new ArrayList<>();
		Map<Key, Node> seen = new HashMap<>();
		Deque<Node> queue = new ArrayDeque<>();
		Node start = Node.newDraft();
		seen.put(start.key(), start);
		queue.add(start);
		while (!queue.isEmpty()) {
			Node node = queue.removeFirst();
			for (LoanAction action : LoanAction.values()) {
				Step step = Step.of(workflow, node, action, violations);
				property.accept(step);
				Node next = step.isChange() ? node.after(step.decision()) : null;
				if (next != null && seen.putIfAbsent(next.key(), next) == null) {
					queue.add(next);
				}
			}
		}
		// The walk itself must reach every status it can, or the properties above prove little. With the APPROVE
		// condition unmet, nothing after Credit approved is reachable.
		Set<LoanStatus> reachable = conditionMet ? EnumSet.allOf(LoanStatus.class)
				: EnumSet.of(DRAFT, SUBMITTED, IN_ASSESSMENT, ON_HOLD, DECLINED, WITHDRAWN, EXPIRED);
		assertThat(seen.keySet()).extracting(Key::status).containsOnlyElementsOf(reachable).containsAll(reachable);
		assertThat(violations).as("property violations").isEmpty();
	}

	/** What the walk tells two states apart by: everything the workflow reads except the application's details. */
	private record Key(LoanStatus status, LoanAction lastAction, LoanStatus statusBeforeHold, boolean contractSent,
			boolean submitted) {
	}

	/** A reachable state, with the step that first reached it, so a failure can show its path. */
	private record Node(WorkflowState state, Node parent, LoanAction via) {

		static Node newDraft() {
			return new Node(LoanWorkflowTest.state(DRAFT), null, null);
		}

		Key key() {
			return new Key(this.state.status(), this.state.lastAction(), this.state.statusBeforeHold(),
					this.state.contractSentOn() != null, this.state.submitted());
		}

		LoanAction lastAction() {
			return this.state.lastAction();
		}

		LoanStatus statusBeforeHold() {
			return this.state.statusBeforeHold();
		}

		/** The state after a change, kept the way task 2 will derive it from the history. */
		Node after(WorkflowDecision decision) {
			LoanAction action = decision.action();
			LoanStatus beforeHold = (action == PUT_ON_HOLD) ? decision.from()
					: (action == RELEASE_HOLD) ? null : this.state.statusBeforeHold();
			var contractSentOn = (action == SEND_CONTRACT) ? LoanWorkflowTest.CONTRACT_SENT_ON
					: this.state.contractSentOn();
			return new Node(new WorkflowState(LoanWorkflowTest.application(decision.to()), action, beforeHold,
					contractSentOn, this.state.submitted() || action == LoanAction.SUBMIT), this, action);
		}

		/** The status the application had at the latest PUT_ON_HOLD on the path to here. */
		LoanStatus statusWhenPutOnHold() {
			for (Node node = this; node.parent != null; node = node.parent) {
				if (node.via == PUT_ON_HOLD) {
					return node.parent.state.status();
				}
			}
			return null;
		}

		String path() {
			List<String> steps = new ArrayList<>();
			for (Node node = this; node.parent != null; node = node.parent) {
				steps.addFirst(node.via.name());
			}
			steps.addFirst("create");
			return String.join(" → ", steps);
		}

	}

	/** One action tried in one state: the decision, or the error it was rejected with. */
	private record Step(Node node, LoanAction action, WorkflowDecision decision, ErrorResponseException error,
			List<String> violations) {

		static Step of(LoanWorkflow workflow, Node node, LoanAction action, List<String> violations) {
			try {
				return new Step(node, action, workflow.decide(node.state(), LoanWorkflowTest.validRequest(action)),
						null, violations);
			}
			catch (ErrorResponseException ex) {
				return new Step(node, action, null, ex, violations);
			}
		}

		boolean isChange() {
			return this.decision != null && this.decision.kind() == WorkflowDecision.Kind.CHANGE;
		}

		boolean isRepeat() {
			return this.decision != null && this.decision.kind() == WorkflowDecision.Kind.REPEAT;
		}

		String outcome() {
			return (this.decision != null) ? this.decision.toString() : this.error.getBody().getDetail();
		}

		void check(boolean holds, String problem) {
			if (!holds) {
				this.violations.add(this.node.path() + " → " + this.action + ": " + problem + " (" + outcome() + ")");
			}
		}

	}

}
