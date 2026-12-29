package com.example.loanportal.loan.controller;

import com.example.loanportal.api.FinancialDetailsApi;
import com.example.loanportal.api.model.FinancialDetails;
import com.example.loanportal.loan.service.FinancialDetailsResult;
import com.example.loanportal.loan.service.FinancialDetailsService;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Implements {@link FinancialDetailsApi}, generated from {@code src/main/resources/api.yml} (LP-20): 201 when an
 * application's details are recorded for the first time, 200 when they are replaced (D-1).
 */
@RestController
class FinancialDetailsController implements FinancialDetailsApi {

	private final FinancialDetailsService service;

	FinancialDetailsController(FinancialDetailsService service) {
		this.service = service;
	}

	@Override
	public ResponseEntity<FinancialDetails> getFinancialDetails(Long id) {
		return ResponseEntity.ok(this.service.get(id));
	}

	@Override
	public ResponseEntity<FinancialDetails> recordFinancialDetails(Long id, FinancialDetails financialDetails) {
		FinancialDetailsResult result = this.service.replace(id, financialDetails);
		return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.details());
	}

}
