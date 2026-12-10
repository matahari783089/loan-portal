package com.example.loanportal.loan.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.mapper.LoanApplicationMapper;
import com.example.loanportal.loan.repository.LoanApplicationRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoanApplicationService {

	private final LoanApplicationRepository repository;

	private final LoanApplicationMapper mapper;

	private final Clock clock;

	public LoanApplicationService(LoanApplicationRepository repository, LoanApplicationMapper mapper, Clock clock) {
		this.repository = repository;
		this.mapper = mapper;
		this.clock = clock;
	}

	@Transactional
	public List<LoanApplicationResponse> listLoanApplications() {
		List<LoanApplication> allApplications = this.repository.findAll();
		List<LoanApplicationResponse> result = new ArrayList<>();
		allApplications.forEach(loanApplication -> result.add(this.mapper.toResponse(loanApplication)));
		return result;
	}

	@Transactional
	public LoanApplicationResponse submit(LoanApplicationRequest request) {
		LoanApplication entity = new LoanApplication(request.getApplicantName(), request.getEmail(),
				request.getAmount(), request.getTermMonths(), LoanStatus.SUBMITTED, Instant.now(this.clock));
		return this.mapper.toResponse(this.repository.save(entity));
	}

	@Transactional(readOnly = true)
	public LoanApplicationResponse get(long id) {
		return this.mapper.toResponse(find(id));
	}

	@Transactional
	public LoanApplicationResponse update(long id, LoanApplicationRequest request) {
		LoanApplication entity = find(id);
		if (entity.getStatus() != LoanStatus.SUBMITTED) {
			throw new LoanApplicationNotEditableException(id, entity.getStatus());
		}
		entity.updateDetails(request.getApplicantName(), request.getEmail(), request.getAmount(),
				request.getTermMonths());
		// The entity is managed, so the change is flushed when the transaction commits.
		return this.mapper.toResponse(entity);
	}

	private LoanApplication find(long id) {
		return this.repository.findById(id).orElseThrow(() -> new LoanApplicationNotFoundException(id));
	}

}
