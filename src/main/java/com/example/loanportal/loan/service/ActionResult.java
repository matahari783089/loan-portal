package com.example.loanportal.loan.service;

import com.example.loanportal.api.model.LoanApplicationResponse;

/**
 * The application after an action: the same one, or for {@code REINSTATE} the new Draft. {@code created} is true only
 * when this action made a new application, so the API answers 201 (D-8, D-9).
 */
public record ActionResult(LoanApplicationResponse application, boolean created) {

}
