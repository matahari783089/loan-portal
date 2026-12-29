package com.example.loanportal.loan;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;

import com.example.loanportal.FinancialDetailsExamples;
import com.example.loanportal.api.model.FinancialDetails;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LP-20 P-3: the amount rule on every amount field of the generated model, for boundary values and inputs from a
 * {@link Random} with a fixed seed, so a failure can be rerun.
 */
class FinancialDetailsAmountPropertiesTest {

	private static final long SEED = 20L;

	private static final int RANDOM_AMOUNTS = 300;

	private static final List<String> AMOUNTS = FinancialDetailsExamples.AMOUNTS;

	private static ValidatorFactory factory;

	private static Validator validator;

	@BeforeAll
	static void openValidator() {
		factory = Validation.buildDefaultValidatorFactory();
		validator = factory.getValidator();
	}

	@AfterAll
	static void closeValidator() {
		factory.close();
	}

	@ParameterizedTest(name = "LP-20 P-3 {0} is accepted exactly from 0.01 to 100,000,000.00 with at most 2 decimal places")
	@FieldSource("AMOUNTS")
	void anAmountIsAcceptedExactlyWithinTheRule(String field) {
		List<String> failures = new ArrayList<>();
		int accepted = 0;
		for (BigDecimal amount : amounts()) {
			boolean valid = amount.compareTo(new BigDecimal("0.01")) >= 0
					&& amount.compareTo(new BigDecimal("100000000.00")) <= 0
					&& amount.movePointRight(2).stripTrailingZeros().scale() <= 0;
			FinancialDetails details = FinancialDetailsExamples
				.details(FinancialDetailsExamples.with(field, amount.toPlainString()));
			Set<ConstraintViolation<FinancialDetails>> violations = validator.validate(details);
			boolean onlyThisField = violations.stream()
				.allMatch(violation -> violation.getPropertyPath().toString().equals(field));
			if (violations.isEmpty() != valid || !onlyThisField) {
				failures.add(amount.toPlainString() + ": expected " + (valid ? "accepted" : "refused") + ", got "
						+ violations);
			}
			accepted += valid ? 1 : 0;
		}

		assertThat(failures).as("seed %d", SEED).isEmpty();
		assertThat(accepted).as("accepted amounts among the inputs").isBetween(50, amounts().size() - 50);
	}

	private static List<BigDecimal> amounts() {
		List<BigDecimal> amounts = new ArrayList<>();
		for (String boundary : List.of("0", "0.00", "-0.01", "0.001", "0.009", "0.01", "0.010", "0.011", "0.02", "1",
				"1.005", "99999999.99", "99999999.999", "100000000", "100000000.00", "100000000.001", "100000000.01",
				"100000001")) {
			amounts.add(new BigDecimal(boundary));
		}
		Random random = new Random(SEED);
		for (int i = 0; i < RANDOM_AMOUNTS; i++) {
			// Up to 34 bits of digits and 0 to 4 decimal places: some too large, some too fine, some negative.
			BigInteger digits = new BigInteger(1 + random.nextInt(34), random);
			BigDecimal amount = new BigDecimal(digits, random.nextInt(5));
			amounts.add((random.nextInt(10) == 0) ? amount.negate() : amount);
		}
		return amounts;
	}

}
