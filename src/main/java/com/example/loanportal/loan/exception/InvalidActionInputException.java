package com.example.loanportal.loan.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * A field of an action request breaks a rule that depends on the action (LP-2 AC-23, AC-24, D-10), such as a reason
 * code the action doesn't accept. The detail names the field and the rule, like the 400s for request parameters.
 */
public class InvalidActionInputException extends ErrorResponseException {

	private final String field;

	public InvalidActionInputException(String field, String rule) {
		super(HttpStatus.BAD_REQUEST, body(field, rule), null);
		this.field = field;
	}

	public String field() {
		return this.field;
	}

	private static ProblemDetail body(String field, String rule) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
				"Invalid action: " + field + " " + rule);
		body.setProperty("field", field);
		return body;
	}

}
