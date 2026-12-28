package com.example.loanportal.repayment.service;

import com.example.loanportal.repayment.exception.AmountTooSmallForTermException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Calculator-level test cases from {@code docs/specs/LP-3-repayment-calculator/test-cases.md}. Expected values are the
 * worked examples (W-n), written as decimal strings: no {@code double} anywhere (D-5). {@code isEqualTo} on
 * {@link BigDecimal} also checks the scale, so 1914.0 would not pass for 1914.00.
 */
class RepaymentCalculatorTest {

	private final RepaymentCalculator calculator = new RepaymentCalculator();

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', textBlock = """
			LP-3 TC-1.1 W-1 $25,000 at 6.5% over 48 months      | 25000.00  | 6.50  | 48  | 592.87
			LP-3 TC-2.1 W-2 $300,000 at 6.59% over 360 months   | 300000.00 | 6.59  | 360 | 1914.00
			LP-3 TC-3.1 W-3 0% rate: $10,000 over 12 months     | 10000.00  | 0.00  | 12  | 833.33
			LP-3 TC-3.2 W-4 0% rate: $1,000 over 6 months       | 1000.00   | 0.00  | 6   | 166.67
			LP-3 TC-3.3 W-9 0% rate: $50 over 6 months          | 50.00     | 0.00  | 6   | 8.33
			LP-3 TC-4.1 W-1 exact 592.8738 rounds down          | 25000.00  | 6.50  | 48  | 592.87
			LP-3 TC-4.2 W-2 exact 1,913.9954 rounds up          | 300000.00 | 6.59  | 360 | 1914.00
			LP-3 TC-4.3 W-5 small loan, short term              | 1000.00   | 5.00  | 6   | 169.11
			LP-3 TC-4.3 W-6 maximum rate and term               | 500000.00 | 25.00 | 360 | 10422.89
			LP-3 TC-4.3 W-7 tiny non-zero rate uses the formula | 100000.00 | 0.01  | 360 | 278.20
			LP-3 TC-4.3 W-8 above the loan application limit    | 600000.00 | 6.59  | 360 | 3827.99
			LP-3 TC-4.4 W-11 exactly half a cent rounds up      | 100.20    | 0.00  | 8   | 12.53
			""")
	void monthlyRepayment(String testCase, BigDecimal amount, BigDecimal annualRate, int termMonths,
			BigDecimal expected) {
		assertThat(this.calculator.monthlyRepayment(amount, annualRate, termMonths)).isEqualTo(expected);
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', textBlock = """
			LP-3 TC-16.1 $1 at 0% over 360 months rounds to $0.00   | 1.00 | 0.00 | 360
			LP-3 TC-16.2 $0.01 at 0% over 6 months rounds to $0.00  | 0.01 | 0.00 | 6
			""")
	void amountTooSmallForTerm(String testCase, BigDecimal amount, BigDecimal annualRate, int termMonths) {
		assertThatThrownBy(() -> this.calculator.monthlyRepayment(amount, annualRate, termMonths))
			.isInstanceOf(AmountTooSmallForTermException.class);
	}

}
