package com.example.loanportal.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The annotated number must be a whole multiple of {@link #value()}; for example {@code @MultipleOf("0.01")} allows at
 * most 2 decimal places. A {@code null} value is valid, so a missing value is left to {@code @NotNull}.
 * <p>
 * Generated code gets this annotation wherever {@code api.yml} has {@code multipleOf}, through the template override in
 * {@code src/main/openapi-templates/beanValidationCore.mustache}.
 */
@Documented
@Constraint(validatedBy = MultipleOfValidator.class)
@Target({ ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER, ElementType.TYPE_USE })
@Retention(RetentionPolicy.RUNTIME)
public @interface MultipleOf {

	/** The step, as a decimal string such as {@code "0.01"}. */
	String value();

	String message() default "must be a multiple of {value}";

	Class<?>[] groups() default {};

	Class<? extends Payload>[] payload() default {};

}
