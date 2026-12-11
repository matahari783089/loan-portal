package com.example.loanportal.validation;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-9.3 (AC-9): {@code @MultipleOf("0.01")} allows at most 2 decimal places.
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

	@ParameterizedTest(name = "TC-9.3 {0} is {1}")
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

}
