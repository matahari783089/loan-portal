package com.example.loanportal.loan.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** The application exists but has no financial details: a 404 with its own text (LP-20 AC-16, D-1). */
public class FinancialDetailsNotFoundException extends ErrorResponseException {

	public FinancialDetailsNotFoundException(long loanApplicationId) {
		super(HttpStatus.NOT_FOUND, ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
				"Loan application " + loanApplicationId + " has no financial details"), null);
	}

}
