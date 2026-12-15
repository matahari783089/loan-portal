package com.example.loanportal.loan.service;

import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;

/**
 * A rule about an application's data that must hold before an action is allowed (LP-2 D-6), such as "a credit check
 * less than 90 days old" for {@code APPROVE} (LP-23). Each one is a Spring bean; {@link LoanWorkflow} collects them.
 * There are none yet.
 */
public interface ActionCondition {

	/** The action this condition guards. */
	LoanAction action();

	/** A short name users see, such as "credit check". */
	String name();

	ConditionResult evaluate(LoanApplication application);

}
