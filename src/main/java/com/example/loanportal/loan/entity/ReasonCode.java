package com.example.loanportal.loan.entity;

/**
 * Why an application was declined, withdrawn or put on hold, or why its contract wasn't signed (LP-2 D-12). Which
 * action accepts which code is decided by {@code LoanWorkflow}. MIGRATED marks applications declined before LP-2.
 */
public enum ReasonCode {

	CREDIT_HISTORY, AFFORDABILITY, SECURITY_VALUE, LENDING_POLICY, INCOMPLETE_INFORMATION,

	BORROWER_DECLINED, CONTRACT_EXPIRED,

	FRAUD_REVIEW, AWAITING_DOCUMENTS, APPLICANT_REQUEST, HOST_BOOKING_FAILED,

	NO_LONGER_NEEDED, ANOTHER_LENDER, CHANGED_CIRCUMSTANCES,

	OTHER, MIGRATED

}
