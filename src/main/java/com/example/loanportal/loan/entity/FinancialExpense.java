package com.example.loanportal.loan.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** One of the household's living expenses (LP-20). */
@Entity
public class FinancialExpense extends FinancialEntry {

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private ExpenseType type;

	@Column(nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private PaymentFrequency frequency;

	protected FinancialExpense() {
	}

	FinancialExpense(FinancialDetails financialDetails, ExpenseType type, BigDecimal amount, PaymentFrequency frequency) {
		super(financialDetails);
		this.type = type;
		this.amount = cents(amount);
		this.frequency = frequency;
	}

	public ExpenseType getType() {
		return this.type;
	}

	public BigDecimal getAmount() {
		return this.amount;
	}

	public PaymentFrequency getFrequency() {
		return this.frequency;
	}

}
