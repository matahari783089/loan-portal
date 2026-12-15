package com.example.loanportal.loan.service;

import java.util.List;

import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.ReasonCode;

/**
 * An action the application's current status allows, as listed to users (LP-2 AC-22). It is {@code available} only when
 * every one of its conditions is met.
 */
public record ActionOption(LoanAction action, ActorRole role, List<ReasonCode> reasonCodes, boolean reasonRequired,
		List<ConditionResult> conditions, boolean available) {

	public ActionOption {
		reasonCodes = List.copyOf(reasonCodes);
		conditions = List.copyOf(conditions);
	}

}
