package com.example.loanportal.loan.service;

import com.example.loanportal.api.model.FinancialDetails;

/**
 * The financial details as stored. {@code created} is true when the application had none before, so the API answers 201
 * (LP-20 D-1).
 */
public record FinancialDetailsResult(FinancialDetails details, boolean created) {

}
