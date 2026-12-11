package com.example.loanportal.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

import java.math.BigDecimal;

/**
 * Checks {@link MultipleOf} on {@link BigDecimal} values with exact decimal arithmetic.
 */
public class MultipleOfValidator implements ConstraintValidator<MultipleOf, BigDecimal> {

	private BigDecimal step;

	@Override
	public void initialize(MultipleOf constraint) {
		this.step = new BigDecimal(constraint.value());
		if (this.step.signum() <= 0) {
			throw new IllegalArgumentException("@MultipleOf needs a step greater than 0, got " + constraint.value());
		}
	}

	@Override
	public boolean isValid(BigDecimal value, ConstraintValidatorContext context) {
		throw new UnsupportedOperationException("Not implemented yet");
	}

}
