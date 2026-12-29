package com.example.loanportal.loan.service;

import com.example.loanportal.api.model.FinancialDetails;

import org.springframework.stereotype.Service;

/**
 * The financial details an applicant declares (LP-20 part 1). Only a skeleton until LP-20 task 5, so that the tests
 * compile and fail.
 */
@Service
public class FinancialDetailsService {

	/** Records the details of a Draft, replacing any it has (AC-1, AC-2). */
	public FinancialDetailsResult replace(long loanApplicationId, FinancialDetails details) {
		throw new UnsupportedOperationException("LP-20 task 5");
	}

	/** The details recorded for an application, in any status (AC-14). */
	public FinancialDetails get(long loanApplicationId) {
		throw new UnsupportedOperationException("LP-20 task 5");
	}

}
