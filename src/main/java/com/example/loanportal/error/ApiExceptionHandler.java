package com.example.loanportal.error;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import tools.jackson.core.JacksonException;

import com.example.loanportal.CurrentUser;
import com.example.loanportal.audit.entity.AuditEventType;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.validation.MultipleOf;

/**
 * Turns Spring MVC's exceptions into RFC 9457 problem details, as Spring Boot's own handler would, with one change:
 * an invalid request parameter's detail names the parameter and the rule it breaks, e.g.
 * {@code "Invalid request parameters: amount must be at least 0.01"} (LP-3 D-7). Spring's default detail is only
 * "Validation failure". Spring Boot's handler steps aside because this class is a {@link ResponseEntityExceptionHandler}.
 * <p>
 * LP-2 adds the same for request bodies, a field Jackson can't read, and a 409 for a concurrent change (D-5, D-10).
 */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	private final AuditLog auditLog;

	private final CurrentUser currentUser;

	ApiExceptionHandler(AuditLog auditLog, CurrentUser currentUser) {
		this.auditLog = auditLog;
		this.currentUser = currentUser;
	}

	/**
	 * A business rule's problem detail, as Spring answers it; a 403, the caller's role refused for an action or the
	 * approval limit ({@code ActionNotPermittedException}, {@code ApprovalLimitException}), is recorded as an
	 * {@code ACCESS_DENIED} audit event first, with the detail's fixed text as the reason (LP-4 AC-20, D-17).
	 * Recording never throws, so the answer is the same (AC-23).
	 */
	@Override
	protected @Nullable ResponseEntity<Object> handleErrorResponseException(ErrorResponseException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		if (status.value() == HttpStatus.FORBIDDEN.value() && request instanceof ServletWebRequest servlet) {
			HttpServletRequest http = servlet.getRequest();
			this.auditLog.recordRefusal(AuditEventType.ACCESS_DENIED, this.currentUser.username(), http.getMethod(),
					http.getRequestURI(), String.valueOf(ex.getBody().getDetail()));
		}
		return super.handleErrorResponseException(ex, headers, status, request);
	}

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

	@Override
	protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		List<String> problems = new ArrayList<>();
		for (FieldError error : ex.getBindingResult().getFieldErrors()) {
			problems.add(error.getField() + " " + rule(error));
		}
		if (!problems.isEmpty()) {
			ex.getBody().setDetail("Invalid request content: " + String.join("; ", problems));
		}
		return handleExceptionInternal(ex, null, headers, status, request);
	}

	/**
	 * A body that can't be read: for a value of the wrong kind, such as an action {@code api.yml} doesn't list, the
	 * detail names the field (LP-2 AC-23, AC-29); for broken JSON it stays Spring's "Failed to read request".
	 */
	@Override
	protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex,
			HttpHeaders headers, HttpStatusCode status, WebRequest request) {
		String field = fieldPath(ex);
		String detail = field.isEmpty() ? "Failed to read request"
				: "Invalid request content: " + field + " has a value that isn't allowed";
		ProblemDetail body = createProblemDetail(ex, status, detail, null, null, request);
		return handleExceptionInternal(ex, body, headers, status, request);
	}

	/**
	 * Two actions read the same version of an application and the other committed first (LP-2 AC-21, D-5): a 409 that
	 * asks the client to reload, rather than a 500.
	 */
	@ExceptionHandler(OptimisticLockingFailureException.class)
	ResponseEntity<ProblemDetail> handleConcurrentChange(OptimisticLockingFailureException ex) {
		log.info("Concurrent change rejected: {}", ex.getMessage());
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"The application was changed by another action; reload it and try again.");
		return ResponseEntity.status(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body);
	}

	/** The JSON path of the field Jackson couldn't read, such as {@code action}; empty when there isn't one. */
	private static String fieldPath(HttpMessageNotReadableException ex) {
		for (Throwable cause = ex.getCause(); cause != null; cause = cause.getCause()) {
			if (cause instanceof JacksonException jackson) {
				return jackson.getPath()
					.stream()
					.map(JacksonException.Reference::getPropertyName)
					.filter(Objects::nonNull)
					.collect(Collectors.joining("."));
			}
		}
		return "";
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
		try {
			return describe(result.unwrap(error, ConstraintViolation.class));
		}
		catch (IllegalArgumentException notBeanValidation) {
			return String.valueOf(error.getDefaultMessage());
		}
	}

	private static String rule(FieldError error) {
		try {
			return describe(error.unwrap(ConstraintViolation.class));
		}
		catch (IllegalArgumentException notBeanValidation) {
			return String.valueOf(error.getDefaultMessage());
		}
	}

	private static String describe(ConstraintViolation<?> violation) {
		Annotation constraint = violation.getConstraintDescriptor().getAnnotation();
		return switch (constraint) {
			case DecimalMin min -> (min.inclusive() ? "must be at least " : "must be greater than ") + min.value();
			case DecimalMax max -> (max.inclusive() ? "must be at most " : "must be less than ") + max.value();
			case Min min -> "must be at least " + min.value();
			case Max max -> "must be at most " + max.value();
			case Size size when size.min() == 0 && violation.getInvalidValue() instanceof Collection<?> ->
				"must have at most " + size.max() + " entries";
			case Size size when size.min() == 0 -> "must be at most " + size.max() + " characters";
			case Size size -> "must be " + size.min() + " to " + size.max() + " characters";
			case MultipleOf multipleOf -> "must be a multiple of " + multipleOf.value();
			default -> violation.getMessage();
		};
	}

}
