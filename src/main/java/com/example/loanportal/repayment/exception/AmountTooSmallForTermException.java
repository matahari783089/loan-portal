package com.example.loanportal.repayment.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * The amount is so small that the rounded monthly repayment is $0.00 (D-4, AC-16).
 */
public class AmountTooSmallForTermException extends ErrorResponseException {

	public AmountTooSmallForTermException() {
		super(HttpStatus.BAD_REQUEST, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
				"The amount is too small for the term: the monthly repayment would round to $0.00"), null);
	}

}
