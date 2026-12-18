package com.example.loanportal.loan.controller;

import java.net.URI;
import java.util.List;

import com.example.loanportal.api.LoanApplicationActionsApi;
import com.example.loanportal.api.LoanApplicationsApi;
import com.example.loanportal.api.model.ActionOption;
import com.example.loanportal.api.model.ActionRequest;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.api.model.StatusChange;
import com.example.loanportal.loan.service.ActionResult;
import com.example.loanportal.loan.service.LoanApplicationService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/**
 * Implements {@link LoanApplicationActionsApi}, generated from {@code api.yml}: the workflow's actions on an
 * application (LP-2 D-9). A {@code REINSTATE} answers 201 with the new Draft; every other action 200.
 */
@RestController
class LoanApplicationActionsController implements LoanApplicationActionsApi {

	private final LoanApplicationService service;

	LoanApplicationActionsController(LoanApplicationService service) {
		this.service = service;
	}

	@Override
	public ResponseEntity<List<ActionOption>> listLoanApplicationActions(Long id) {
		return ResponseEntity.ok(this.service.availableActions(id));
	}

	@Override
	public ResponseEntity<List<StatusChange>> getLoanApplicationHistory(Long id) {
		return ResponseEntity.ok(this.service.history(id));
	}

	@Override
	public ResponseEntity<LoanApplicationResponse> performLoanApplicationAction(Long id, ActionRequest request) {
		ActionResult result = this.service.perform(id, request);
		if (!result.created()) {
			return ResponseEntity.ok(result.application());
		}
		URI location = URI.create(
				LoanApplicationsApi.PATH_CREATE_LOAN_APPLICATION + "/" + result.application().getId());
		return ResponseEntity.created(location).body(result.application());
	}

}
