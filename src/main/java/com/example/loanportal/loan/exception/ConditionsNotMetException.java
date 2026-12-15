package com.example.loanportal.loan.exception;

import java.util.LinkedHashMap;
import java.util.SequencedMap;
import java.util.stream.Collectors;

import com.example.loanportal.loan.entity.LoanAction;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * The action is allowed from the status, but some of its conditions aren't met (LP-2 AC-8, D-10). The detail names
 * every unmet condition and why.
 */
public class ConditionsNotMetException extends ErrorResponseException {

	/**
	 * @param unmet each unmet condition's name and why it isn't met, in the order they were checked; names are
	 * unique per action
	 */
	public ConditionsNotMetException(LoanAction action, SequencedMap<String, String> unmet) {
		super(HttpStatus.CONFLICT, body(action, unmet), null);
	}

	private static ProblemDetail body(LoanAction action, SequencedMap<String, String> unmet) {
		String conditions = unmet.entrySet()
			.stream()
			.map(condition -> condition.getKey() + ": " + condition.getValue())
			.collect(Collectors.joining("; "));
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				action + " needs every condition met: " + conditions);
		body.setProperty("action", action);
		body.setProperty("unmetConditions", new LinkedHashMap<>(unmet));
		return body;
	}

}
