package com.example.loanportal.loan.exception;

import java.math.BigDecimal;
import java.math.RoundingMode;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Approving an application above the approval limit needs the Manager role (LP-4 AC-14, D-11). The detail names the
 * limit at scale 2; so does the property {@code managerLimit}.
 */
public class ApprovalLimitException extends ErrorResponseException {

	public ApprovalLimitException(BigDecimal managerLimit) {
		super(HttpStatus.FORBIDDEN, body(managerLimit.setScale(2, RoundingMode.UNNECESSARY)), null);
	}

	private static ProblemDetail body(BigDecimal limit) {
		ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN,
				"Approving an application above " + limit.toPlainString() + " needs the Manager role");
		body.setProperty("managerLimit", limit);
		return body;
	}

}
