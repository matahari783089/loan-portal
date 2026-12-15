package com.example.loanportal.loan.entity;

import org.jspecify.annotations.Nullable;

/**
 * What made a status change, as the history records it (LP-2 D-11): every {@link LoanAction}, plus {@code CREATE} for
 * a new application and {@code MIGRATED} for the row the V2 migration wrote for each existing one. Neither of those is
 * an action users can ask for, so they aren't in {@link LoanAction}. Constants match {@link LoanAction} by name.
 */
public enum StatusChangeAction {

	CREATE, MIGRATED, SUBMIT, START_ASSESSMENT, APPROVE, DECLINE, SEND_CONTRACT, RECORD_SIGNATURE,
	RECORD_CONTRACT_NOT_SIGNED, PUT_ON_HOLD, RELEASE_HOLD, RECORD_SETTLEMENT, WITHDRAW, REINSTATE, EXPIRE;

	public static StatusChangeAction of(LoanAction action) {
		return valueOf(action.name());
	}

	/** The workflow action, or {@code null} for {@code CREATE} and {@code MIGRATED}. */
	public @Nullable LoanAction toLoanAction() {
		return switch (this) {
			case CREATE, MIGRATED -> null;
			default -> LoanAction.valueOf(name());
		};
	}

}
