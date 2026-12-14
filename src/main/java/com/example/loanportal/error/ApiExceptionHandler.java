package com.example.loanportal.error;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jspecify.annotations.Nullable;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.List;

import com.example.loanportal.validation.MultipleOf;

/**
 * Turns Spring MVC's exceptions into RFC 9457 problem details, as Spring Boot's own handler would, with one change:
 * an invalid request parameter's detail names the parameter and the rule it breaks, e.g.
 * {@code "Invalid request parameters: amount must be at least 0.01"} (LP-3 D-7). Spring's default detail is only
 * "Validation failure". Spring Boot's handler steps aside because this class is a {@link ResponseEntityExceptionHandler}.
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	@Override
	protected @Nullable ResponseEntity<Object> handleHandlerMethodValidationException(
			HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		List<String> problems = new ArrayList<>();
		for (ParameterValidationResult result : ex.getParameterValidationResults()) {
			String name = parameterName(result);
			for (MessageSourceResolvable error : result.getResolvableErrors()) {
				problems.add(name + " " + rule(result, error));
			}
		}
		if (!problems.isEmpty()) {
			ex.getBody().setDetail("Invalid request parameters: " + String.join("; ", problems));
		}
		return handleExceptionInternal(ex, null, headers, status, request);
	}

	/** The name the client used: the {@code @RequestParam} name, else the Java parameter name. */
	private static String parameterName(ParameterValidationResult result) {
		RequestParam requestParam = result.getMethodParameter().getParameterAnnotation(RequestParam.class);
		if (requestParam != null) {
			// name and value are aliases; the generated interfaces set value.
			String requestName = requestParam.name().isEmpty() ? requestParam.value() : requestParam.name();
			if (!requestName.isEmpty()) {
				return requestName;
			}
		}
		String name = result.getMethodParameter().getParameterName();
		return (name != null) ? name : "parameter " + result.getMethodParameter().getParameterIndex();
	}

	/** The broken rule in words, with the limit from the constraint; Bean Validation's own message otherwise. */
	private static String rule(ParameterValidationResult result, MessageSourceResolvable error) {
		ConstraintViolation<?> violation;
		try {
			violation = result.unwrap(error, ConstraintViolation.class);
		}
		catch (IllegalArgumentException notBeanValidation) {
			return String.valueOf(error.getDefaultMessage());
		}
		Annotation constraint = violation.getConstraintDescriptor().getAnnotation();
		return switch (constraint) {
			case DecimalMin min -> (min.inclusive() ? "must be at least " : "must be greater than ") + min.value();
			case DecimalMax max -> (max.inclusive() ? "must be at most " : "must be less than ") + max.value();
			case Min min -> "must be at least " + min.value();
			case Max max -> "must be at most " + max.value();
			case MultipleOf multipleOf -> "must be a multiple of " + multipleOf.value();
			default -> violation.getMessage();
		};
	}

}
