package com.example.loanportal.validation;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-9.3 and TC-9.4 (AC-9): {@code @MultipleOf("0.01")} allows at most 2 decimal places, and other steps are exact
 * too. TC-15.3 (AC-15): a huge exponent is decided at once.
 */
class MultipleOfValidatorTest {

	record Money(@MultipleOf("0.01") BigDecimal value) {
	}

	private static ValidatorFactory factory;

	private static Validator validator;

	@BeforeAll
	static void createValidator() {
		factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@AfterAll
	static void closeValidator() {
		factory.close();
	}

	@ParameterizedTest(name = "LP-3 TC-9.3 {0} is {1}")
	@CsvSource(delimiter = '|', textBlock = """
			100     | accepted
			100.1   | accepted
			100.00  | accepted
			100.001 | rejected
			6.505   | rejected
			""")
	void decimalPlaces(BigDecimal value, String outcome) {
		boolean valid = validator.validate(new Money(value)).isEmpty();

		assertThat(valid).isEqualTo(outcome.equals("accepted"));
	}

	@Test
	void tc93MissingValueIsLeftToTheRequiredCheck() {
		assertThat(validator.validate(new Money(null))).isEmpty();
	}

	record Step(@MultipleOf("0.05") BigDecimal value) {
	}

	/**
	 * Steps other than a power of ten, and negative values, so the check is exact for any step, not just 0.01.
	 */
	@ParameterizedTest(name = "LP-3 TC-9.4 {0} with step 0.05 is {1}")
	@CsvSource(delimiter = '|', textBlock = """
			0.10   | accepted
			0.15   | accepted
			20     | accepted
			-0.35  | accepted
			0      | accepted
			0.12   | rejected
			0.051  | rejected
			""")
	void otherSteps(BigDecimal value, String outcome) {
		boolean valid = validator.validate(new Step(value)).isEmpty();

		assertThat(valid).isEqualTo(outcome.equals("accepted"));
	}

	/**
	 * A huge exponent must be decided at once: {@code BigDecimal.remainder()} would expand 1E999999999 to a billion
	 * digits. 1E999999999 is a whole number, so it is a multiple of 0.01; the range check rejects it separately.
	 */
	@ParameterizedTest(name = "LP-3 TC-15.3 {0} is {1}, within a second")
	@Timeout(value = 1, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
	@CsvSource(delimiter = '|', textBlock = """
			1E999999999   | accepted
			-1E999999999  | accepted
			1E-999999999  | rejected
			""")
	void hugeExponents(BigDecimal value, String outcome) {
		boolean valid = validator.validate(new Money(value)).isEmpty();

		assertThat(valid).isEqualTo(outcome.equals("accepted"));
	}

}
