package com.example.loanportal.repayment.service;

import com.example.loanportal.repayment.exception.AmountTooSmallForTermException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Properties P-1 to P-5 from {@code docs/specs/LP-3-repayment-calculator/test-cases.md}: rules the monthly repayment
 * follows for every valid input. Each runs on the boundary values in every combination, then on inputs from a
 * {@link Random} with a fixed seed, so a failure can be rerun; its display name shows the input. P-6 and P-7 wait for
 * part 2. Values are built from integers and strings, never from {@code double} (D-5).
 */
class RepaymentCalculatorPropertiesTest {

	/** Change the seed only on purpose: a failure found with it must stay reproducible. */
	private static final long SEED = 20261222L;

	private static final int RANDOM_INPUTS = 300;

	/** The input limits in acceptance-criteria.md, as in {@code api.yml}, and the smallest steps the inputs allow. */
	private static final BigDecimal CENT = new BigDecimal("0.01");

	private static final BigDecimal RATE_STEP = new BigDecimal("0.01");

	private static final BigDecimal MAX_AMOUNT = new BigDecimal("100000000.00");

	private static final BigDecimal MAX_RATE = new BigDecimal("25.00");

	private static final BigDecimal ZERO_RATE = new BigDecimal("0.00");

	private static final int MIN_TERM = 6;

	private static final int MAX_TERM = 360;

	/** Half a cent: the most rounding to cents can move one repayment (AC-4). */
	private static final BigDecimal HALF_CENT = new BigDecimal("0.005");

	/** What an amount rejected as too small for the term rounded to (AC-16); see the properties' introduction. */
	private static final BigDecimal REJECTED = new BigDecimal("0.00");

	private final RepaymentCalculator calculator = new RepaymentCalculator();

	record Input(BigDecimal amount, BigDecimal annualRate, int termMonths) {

		@Override
		public String toString() {
			return "$" + this.amount.toPlainString() + " at " + this.annualRate.toPlainString() + "% over "
					+ this.termMonths + " months";
		}

	}

	static List<Input> inputs() {
		List<Input> inputs = new ArrayList<>();
		for (String amount : List.of("0.01", "1.00", "500000.00", "100000000.00")) {
			for (String rate : List.of("0.00", "0.01", "24.99", "25.00")) {
				for (int term : List.of(MIN_TERM, MIN_TERM + 1, MAX_TERM - 1, MAX_TERM)) {
					inputs.add(new Input(new BigDecimal(amount), new BigDecimal(rate), term));
				}
			}
		}
		Random random = new Random(SEED);
		for (int i = 0; i < RANDOM_INPUTS; i++) {
			inputs.add(new Input(randomAmount(random), BigDecimal.valueOf(random.nextInt(2501), 2),
					MIN_TERM + random.nextInt(MAX_TERM - MIN_TERM + 1)));
		}
		return inputs;
	}

	/**
	 * An amount from $0.01 to $100,000,000.00 in cents, with a number of digits chosen first, so small amounts, where
	 * rounding matters most, are as likely as large ones.
	 */
	private static BigDecimal randomAmount(Random random) {
		long upperCents = 1;
		for (int digits = 1 + random.nextInt(10); digits > 0; digits--) {
			upperCents *= 10;
		}
		return BigDecimal.valueOf(1 + random.nextLong(upperCents), 2);
	}

	@ParameterizedTest(name = "LP-3 P-1 has 2 decimal places and is more than $0.00, or is too small: {0}")
	@MethodSource("inputs")
	void repaymentHasTwoDecimalPlacesAndIsPositive(Input input) {
		BigDecimal monthly;
		try {
			monthly = this.calculator.monthlyRepayment(input.amount(), input.annualRate(), input.termMonths());
		}
		catch (AmountTooSmallForTermException ex) {
			return;
		}
		assertThat(monthly.scale()).as("scale of %s", monthly).isEqualTo(2);
		assertThat(monthly.signum()).as("sign of %s", monthly).isPositive();
	}

	@ParameterizedTest(name = "LP-3 P-2 a larger amount never gives a smaller repayment: {0}")
	@MethodSource("inputs")
	void largerAmountNeverGivesSmallerRepayment(Input input) {
		BigDecimal monthly = monthlyOrRejected(input);
		for (BigDecimal larger : List.of(input.amount().add(CENT), input.amount().add(input.amount()))) {
			Input largerInput = new Input(larger.min(MAX_AMOUNT), input.annualRate(), input.termMonths());
			assertThat(monthlyOrRejected(largerInput)).as(largerInput.toString())
				.isGreaterThanOrEqualTo(monthly);
		}
	}

	@ParameterizedTest(name = "LP-3 P-3 a higher rate never gives a smaller repayment: {0}")
	@MethodSource("inputs")
	void higherRateNeverGivesSmallerRepayment(Input input) {
		BigDecimal monthly = monthlyOrRejected(input);
		Input higher = new Input(input.amount(), input.annualRate().add(RATE_STEP).min(MAX_RATE),
				input.termMonths());
		assertThat(monthlyOrRejected(higher)).as(higher.toString()).isGreaterThanOrEqualTo(monthly);
		Input zeroRate = new Input(input.amount(), ZERO_RATE, input.termMonths());
		assertThat(monthlyOrRejected(zeroRate)).as(zeroRate.toString()).isLessThanOrEqualTo(monthly);
	}

	@ParameterizedTest(name = "LP-3 P-4 a longer term never gives a larger repayment: {0}")
	@MethodSource("inputs")
	void longerTermNeverGivesLargerRepayment(Input input) {
		BigDecimal monthly = monthlyOrRejected(input);
		for (int longer : List.of(Math.min(input.termMonths() + 1, MAX_TERM), MAX_TERM)) {
			Input longerInput = new Input(input.amount(), input.annualRate(), longer);
			assertThat(monthlyOrRejected(longerInput)).as(longerInput.toString()).isLessThanOrEqualTo(monthly);
		}
	}

	@ParameterizedTest(name = "LP-3 P-5 at 0%, repayment × term is within half a cent × term of the amount: {0}")
	@MethodSource("inputs")
	void zeroRateRepaymentsAddUpToTheAmountWithinRounding(Input input) {
		Input zeroRate = new Input(input.amount(), ZERO_RATE, input.termMonths());
		BigDecimal monthly;
		try {
			monthly = this.calculator.monthlyRepayment(zeroRate.amount(), ZERO_RATE, zeroRate.termMonths());
		}
		catch (AmountTooSmallForTermException ex) {
			// No monthly repayment to check: P-1 and TC-16.1 cover the rejection.
			return;
		}
		BigDecimal term = BigDecimal.valueOf(zeroRate.termMonths());
		BigDecimal difference = monthly.multiply(term).subtract(zeroRate.amount()).abs();
		assertThat(difference).as(zeroRate.toString()).isLessThanOrEqualTo(HALF_CENT.multiply(term));
	}

	private BigDecimal monthlyOrRejected(Input input) {
		try {
			return this.calculator.monthlyRepayment(input.amount(), input.annualRate(), input.termMonths());
		}
		catch (AmountTooSmallForTermException ex) {
			return REJECTED;
		}
	}

}
