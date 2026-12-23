package com.example.loanportal.loan.exception;

import java.util.List;
import java.util.function.Predicate;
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

	private final LoanAction action;

	private final LoanStatus status;

	private final List<LoanAction> allowed;

	public ActionNotAllowedException(LoanAction action, LoanStatus status, List<LoanAction> allowed) {
		super(HttpStatus.CONFLICT, body(action, status, allowed), null);
		this.action = action;
		this.status = status;
		this.allowed = List.copyOf(allowed);
	}

	/**
	 * The same refusal with only the allowed actions the caller may perform, so the 409 never offers an action the
	 * caller couldn't perform (LP-4 AC-18, D-14).
	 */
	public ActionNotAllowedException onlyAllowing(Predicate<LoanAction> mayPerform) {
		return new ActionNotAllowedException(this.action, this.status,
				this.allowed.stream().filter(mayPerform).toList());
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
