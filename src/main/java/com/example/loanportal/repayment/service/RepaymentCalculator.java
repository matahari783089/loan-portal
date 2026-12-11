package com.example.loanportal.repayment.service;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Repayment calculations for LP-3; see {@code docs/specs/LP-3-repayment-calculator/design.md}.
 */
@Service
public class RepaymentCalculator {

	/**
	 * The monthly repayment for a principal and interest loan paid monthly in arrears, rounded to cents (D-1, D-2).
	 */
	public BigDecimal monthlyRepayment(BigDecimal amount, BigDecimal annualRate, int termMonths) {
		throw new UnsupportedOperationException("Not implemented yet");
	}

}
