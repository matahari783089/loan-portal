package com.example.loanportal.loan.service;

import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanStatus;

/**
 * What an allowed action does. For a {@link Kind#REPEAT}, {@code from} and {@code to} are both the current status. A
 * {@code REINSTATE} change expires the original; the caller also makes the new Draft (D-8).
 */
public record WorkflowDecision(Kind kind, LoanAction action, LoanStatus from, LoanStatus to, ActorRole role) {

	public enum Kind {

		/** The status changes, and the change is recorded. */
		CHANGE,

		/** The action already made the latest change: nothing changes and nothing is recorded (AC-19). */
		REPEAT

	}

}
