package com.example.loanportal.loan.entity;

/**
 * Where a loan application is in the assessment workflow (LP-2). Settled, Declined and Expired are final; Withdrawn
 * isn't, because it can still be reinstated or expire. The API has its own copy generated from {@code api.yml}, mapped
 * by name, so a new status goes in both.
 */
public enum LoanStatus {

	DRAFT, SUBMITTED, IN_ASSESSMENT, CREDIT_APPROVED, CONTRACT_SENT, CONTRACT_SIGNED, ON_HOLD, SETTLED, DECLINED,
	WITHDRAWN, EXPIRED;

	public boolean isFinal() {
		return this == SETTLED || this == DECLINED || this == EXPIRED;
	}

}
