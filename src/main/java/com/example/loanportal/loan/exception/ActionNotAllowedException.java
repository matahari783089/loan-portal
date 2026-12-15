package com.example.loanportal.loan.exception;

import java.util.List;
import java.util.stream.Collectors;

import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanStatus;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * The action isn't allowed from the application's current status (LP-2 AC-18, D-10). The detail names the action, the
 * status and the actions its status allows; the same values are in the properties {@code action}, {@code currentStatus}
 * and {@code availableActions}.
 */
public class ActionNotAllowedException extends ErrorResponseException {

	public ActionNotAllowedException(LoanAction action, LoanStatus status, List<LoanAction> allowed) {
		super(HttpStatus.CONFLICT, body(action, status, allowed), null);
	}

	private static ProblemDetail body(LoanAction action, LoanStatus status, List<LoanAction> allowed) {
		String allowedText = allowed.isEmpty() ? "none"
				: allowed.stream().map(LoanAction::name).collect(Collectors.joining(", "));
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				action + " is not allowed for a " + status + " application; available actions: " + allowedText);
		body.setProperty("action", action);
		// Not "status": RFC 9457 reserves it for the HTTP status code (INC-35).
		body.setProperty("currentStatus", status);
		body.setProperty("availableActions", allowed);
		return body;
	}

}
