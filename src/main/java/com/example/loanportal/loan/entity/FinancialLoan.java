package com.example.loanportal.loan.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** One of the applicant's other loans: what is still owed, and each repayment (LP-20 D-6). */
@Entity
public class FinancialLoan extends FinancialEntry {

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private ExistingLoanType type;

	@Column(nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal balance;

	@Column(nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal repayment;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private PaymentFrequency frequency;

	protected FinancialLoan() {
	}

	FinancialLoan(FinancialDetails financialDetails, ExistingLoanType type, BigDecimal balance, BigDecimal repayment,
			PaymentFrequency frequency) {
		super(financialDetails);
		this.type = type;
		this.balance = cents(balance);
		this.repayment = cents(repayment);
		this.frequency = frequency;
	}

	public ExistingLoanType getType() {
		return this.type;
	}

	public BigDecimal getBalance() {
		return this.balance;
	}

	public BigDecimal getRepayment() {
		return this.repayment;
	}

	public PaymentFrequency getFrequency() {
		return this.frequency;
	}

}
