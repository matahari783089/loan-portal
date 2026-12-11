package com.example.loanportal.repayment.service;

import com.example.loanportal.repayment.exception.AmountTooSmallForTermException;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/**
 * Repayment calculations for LP-3; see {@code docs/specs/LP-3-repayment-calculator/design.md}. Inputs are already
 * validated against {@code api.yml} (ranges and at most 2 decimal places); this class applies the business rules.
 */
@Service
public class RepaymentCalculator {

	/** Intermediate results keep full precision; rounding happens only once, to cents (D-5). */
	private static final MathContext PRECISION = MathContext.DECIMAL128;

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	private static final BigDecimal MONTHS_PER_YEAR = BigDecimal.valueOf(12);

	/**
	 * The monthly repayment for a principal and interest loan paid monthly in arrears, rounded to cents (D-1, D-2).
	 * @throws AmountTooSmallForTermException if the repayment rounds to $0.00 (D-4)
	 */
	public BigDecimal monthlyRepayment(BigDecimal amount, BigDecimal annualRate, int termMonths) {
		BigDecimal months = BigDecimal.valueOf(termMonths);
		BigDecimal exact;
		// signum() rather than equals(): 0.00 and 0 have different scales but are both a 0% rate.
		if (annualRate.signum() == 0) {
			exact = amount.divide(months, PRECISION);
		}
		else {
			BigDecimal monthlyRate = annualRate.divide(HUNDRED, PRECISION).divide(MONTHS_PER_YEAR, PRECISION);
			BigDecimal growth = BigDecimal.ONE.add(monthlyRate).pow(termMonths, PRECISION);
			exact = amount.multiply(monthlyRate, PRECISION)
				.multiply(growth, PRECISION)
				.divide(growth.subtract(BigDecimal.ONE), PRECISION);
		}
		BigDecimal monthlyRepayment = exact.setScale(2, RoundingMode.HALF_UP);
		if (monthlyRepayment.signum() == 0) {
			throw new AmountTooSmallForTermException();
		}
		return monthlyRepayment;
	}

}
