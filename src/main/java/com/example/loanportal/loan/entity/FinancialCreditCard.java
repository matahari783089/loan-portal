package com.example.loanportal.loan.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;

/** One of the applicant's credit cards, by its limit, not what is owed on it (LP-20 D-6). */
@Entity
public class FinancialCreditCard extends FinancialEntry {

	@Column(name = "credit_limit", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal limit;

	protected FinancialCreditCard() {
	}

	FinancialCreditCard(FinancialDetails financialDetails, BigDecimal limit) {
		super(financialDetails);
		this.limit = cents(limit);
	}

	public BigDecimal getLimit() {
		return this.limit;
	}

}
