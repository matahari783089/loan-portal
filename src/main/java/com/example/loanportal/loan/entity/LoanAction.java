package com.example.loanportal.loan.entity;

/**
 * The named actions that move a loan application through the workflow (LP-2 acceptance criteria, "Actions"), in the
 * order they are listed to users. Only the daily expiry job does {@code EXPIRE}, so it is never listed (D-16).
 */
public enum LoanAction {

	SUBMIT, START_ASSESSMENT, APPROVE, DECLINE, SEND_CONTRACT, RECORD_SIGNATURE, RECORD_CONTRACT_NOT_SIGNED, PUT_ON_HOLD,
	RELEASE_HOLD, RECORD_SETTLEMENT, WITHDRAW, REINSTATE, EXPIRE

}
