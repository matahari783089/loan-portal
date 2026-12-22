package com.example.loanportal.loan.controller;

import com.example.loanportal.api.LoanApplicationsApi;
import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.api.model.LoanStatus;
import com.example.loanportal.loan.service.LoanApplicationService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * Implements {@link LoanApplicationsApi}, which is generated from
 * {@code src/main/resources/api.yml} together with the request and response models.
 * Request mappings, {@code @RequestBody}, {@code @PathVariable} and {@code @Valid}
 * are declared on the interface.
 */
@RestController
class LoanApplicationController implements LoanApplicationsApi {

	private final LoanApplicationService service;

	LoanApplicationController(LoanApplicationService service) {
		this.service = service;
	}

	@Override
	public ResponseEntity<List<LoanApplicationResponse>> listLoanApplications(LoanStatus status) {
		return ResponseEntity.ok(this.service.listLoanApplications(status));
	}

	@Override
	public ResponseEntity<LoanApplicationResponse> createLoanApplication(LoanApplicationRequest request) {
		LoanApplicationResponse created = this.service.create(request);
		return ResponseEntity.created(URI.create(PATH_CREATE_LOAN_APPLICATION + "/" + created.getId()))
			.body(created);
	}

	@Override
	public ResponseEntity<LoanApplicationResponse> getLoanApplication(Long id) {
		return ResponseEntity.ok(this.service.get(id));
	}

	@Override
	public ResponseEntity<LoanApplicationResponse> updateLoanApplication(Long id, LoanApplicationRequest request) {
		return ResponseEntity.ok(this.service.update(id, request));
	}

}
