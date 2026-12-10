package com.example.loanportal.loan.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class LoanApplicationNotFoundException extends ErrorResponseException {

	public LoanApplicationNotFoundException(long id) {
		super(HttpStatus.NOT_FOUND,
				ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No loan application with id " + id), null);
	}

}
