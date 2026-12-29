package com.example.loanportal.loan.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;

import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

/**
 * One entry in a list of {@link FinancialDetails}, which owns it: it is added and removed only there, and never changed
 * (LP-20 D-2, ADR 0009).
 */
@MappedSuperclass
abstract class FinancialEntry {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// Lazy on purpose: a to-one relation is eager unless it says otherwise (ADR 0009, Caveats).
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "financial_details_id", nullable = false, updatable = false)
	private FinancialDetails financialDetails;

	protected FinancialEntry() {
	}

	FinancialEntry(FinancialDetails financialDetails) {
		this.financialDetails = financialDetails;
	}

	/**
	 * The amount with exactly 2 decimal places. The contract refuses a finer one, so nothing is ever rounded: one that
	 * got this far would throw an {@link ArithmeticException} (D-5).
	 */
	static BigDecimal cents(BigDecimal amount) {
		return amount.setScale(2, RoundingMode.UNNECESSARY);
	}

}
