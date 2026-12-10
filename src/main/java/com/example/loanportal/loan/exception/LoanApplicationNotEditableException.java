package com.example.loanportal.loan.exception;

import com.example.loanportal.loan.entity.LoanStatus;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

public class LoanApplicationNotEditableException extends ErrorResponseException {

	public LoanApplicationNotEditableException(long id, LoanStatus status) {
		super(HttpStatus.CONFLICT, ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"Loan application " + id + " is " + status + " and can no longer be changed"), null);
	}

}
