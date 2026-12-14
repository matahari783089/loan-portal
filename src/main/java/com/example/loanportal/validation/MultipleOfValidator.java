package com.example.loanportal.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.math.BigDecimal;
import java.math.BigInteger;

/**
 * Checks {@link MultipleOf} on {@link BigDecimal} values with exact decimal arithmetic, at a cost that doesn't grow
 * with the size of the value's exponent.
 * <p>
 * Bean Validation runs every constraint on a value, so this check also sees values that {@code maximum} will reject.
 * {@code BigDecimal.remainder()} would have to expand a value such as {@code 1E999999999} to a billion digits, taking
 * minutes of CPU for a 12-character query parameter (LP-3 D-10, AC-15). Instead, with the value written as
 * {@code u × 10^-s} and the step as {@code v × 10^-t} (trailing zeros stripped), the value is a multiple of the step
 * exactly when {@code u × 10^(t - s)} is divisible by {@code v}, which modular exponentiation decides cheaply.
 */
public class MultipleOfValidator implements ConstraintValidator<MultipleOf, BigDecimal> {

	private BigInteger stepDigits;

	private int stepScale;

	@Override
	public void initialize(MultipleOf constraint) {
		BigDecimal step = new BigDecimal(constraint.value());
		if (step.signum() <= 0) {
			throw new IllegalArgumentException("@MultipleOf needs a step greater than 0, got " + constraint.value());
		}
		step = step.stripTrailingZeros();
		this.stepDigits = step.unscaledValue();
		this.stepScale = step.scale();
	}

	@Override
	public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
		// null is left to @NotNull.
		if (value == null || value.signum() == 0) {
			return true;
		}
		BigDecimal stripped = value.stripTrailingZeros();
		BigInteger digits = stripped.unscaledValue().abs();
		long exponent = (long) this.stepScale - stripped.scale();
		if (exponent < 0) {
			// The value needs v × 10^-exponent to divide its digits, but stripped digits never end in 0, so no power
			// of 10 divides them: e.g. 100.001 has 3 decimal places and 0.01 allows 2.
			return false;
		}
		BigInteger powerOfTen = BigInteger.TEN.modPow(BigInteger.valueOf(exponent), this.stepDigits);
		return digits.multiply(powerOfTen).mod(this.stepDigits).signum() == 0;
	}

}
