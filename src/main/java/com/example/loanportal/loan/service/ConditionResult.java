package com.example.loanportal.loan.service;

import org.jspecify.annotations.Nullable;

/**
 * Whether an {@link ActionCondition} is met and, if not, why (LP-2 AC-8, AC-22).
 */
public record ConditionResult(String name, boolean met, @Nullable String reason) {

	public static ConditionResult met(String name) {
		return new ConditionResult(name, true, null);
	}

	public static ConditionResult notMet(String name, String reason) {
		return new ConditionResult(name, false, reason);
	}

}
