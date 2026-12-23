package com.example.loanportal.loan.exception;

import com.example.loanportal.loan.entity.LoanAction;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * The caller's roles don't cover the action's role (LP-4 AC-8, D-6). Thrown before the application is looked up, so
 * the answer says nothing about whether it exists. The detail names the action; so does the property {@code action}.
 */
public class ActionNotPermittedException extends ErrorResponseException {

	public ActionNotPermittedException(LoanAction action) {
		super(HttpStatus.FORBIDDEN, body(action), null);
	}

	private static ProblemDetail body(LoanAction action) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
				"Your role may not perform " + action);
		body.setProperty("action", action);
		return body;
	}

}
