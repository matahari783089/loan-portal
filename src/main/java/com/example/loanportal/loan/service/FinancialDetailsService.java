package com.example.loanportal.loan.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import com.example.loanportal.api.model.FinancialDetails;
import com.example.loanportal.api.model.Household;
import com.example.loanportal.loan.entity.Employment;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.Region;
import com.example.loanportal.loan.exception.FinancialDetailsNotFoundException;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.mapper.FinancialDetailsMapper;
import com.example.loanportal.loan.repository.FinancialDetailsRepository;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The financial details an applicant declares (LP-20 part 1). Never log a {@link FinancialDetails}: its
 * {@code toString()} prints every value (AC-19).
 */
@Service
public class FinancialDetailsService {

	private static final Logger log = LoggerFactory.getLogger(FinancialDetailsService.class);

	private final LoanApplicationRepository applications;

	private final FinancialDetailsRepository repository;

	private final FinancialDetailsMapper mapper;

	private final Clock clock;

	public FinancialDetailsService(LoanApplicationRepository applications, FinancialDetailsRepository repository,
			FinancialDetailsMapper mapper, Clock clock) {
		this.applications = applications;
		this.repository = repository;
		this.mapper = mapper;
		this.clock = clock;
	}

	/**
	 * Records the details of a Draft, replacing any it has (AC-1, AC-2); any other status is a 409 (AC-3). It counts as
	 * a change to the application (AC-5).
	 */
	@Transactional
	public FinancialDetailsResult replace(long loanApplicationId, FinancialDetails details) {
		LoanApplication application = find(loanApplicationId);
		if (application.getStatus() != LoanStatus.DRAFT) {
			throw new LoanApplicationNotEditableException(loanApplicationId, application.getStatus());
		}
		application.detailsRecorded(Instant.now(this.clock));
		// Before any detail is written: if someone else changed the application meanwhile, this fails here as a 409.
		// Without it, two first recordings at once would break the unique constraint, a 500 (D-3).
		this.applications.flush();

		Household household = details.getHousehold();
		Region region = this.mapper.toEntity(household.getRegion());
		Employment employment = this.mapper.toEntity(details.getEmployment());
		Optional<com.example.loanportal.loan.entity.FinancialDetails> existing = this.repository
			.findByLoanApplicationId(loanApplicationId);
		existing.ifPresent(
				found -> found.redeclare(household.getAdults(), household.getDependants(), region, employment));
		com.example.loanportal.loan.entity.FinancialDetails entity = existing
			.orElseGet(() -> new com.example.loanportal.loan.entity.FinancialDetails(loanApplicationId,
					household.getAdults(), household.getDependants(), region, employment));
		this.mapper.addEntries(details, entity);
		this.repository.save(entity);
		log.info("Financial details of loan application {} {}", loanApplicationId,
				existing.isPresent() ? "replaced" : "recorded");
		return new FinancialDetailsResult(this.mapper.toResponse(entity), existing.isEmpty());
	}

	/**
	 * The details recorded for an application, in any status (AC-14); a 404 of its own if there are none (AC-16).
	 * It takes several queries, so they all read one snapshot: at the default isolation level, a replacement committed
	 * between two of them would give a mix of old and new figures that nobody declared. A caller with a
	 * transaction of its own must start it at {@code REPEATABLE_READ} too: this method would join it, and its own level
	 * would be ignored without an error.
	 */
	@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
	public FinancialDetails get(long loanApplicationId) {
		find(loanApplicationId);
		return this.repository.findByLoanApplicationId(loanApplicationId)
			.map(this.mapper::toResponse)
			.orElseThrow(() -> new FinancialDetailsNotFoundException(loanApplicationId));
	}

	/**
	 * Copies an application's details, if it has any, to the Draft it is reinstated as (AC-20, AC-21, D-11). For
	 * {@code LoanApplicationService}, inside the transaction that reinstates it.
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void copy(long fromApplicationId, long toApplicationId) {
		this.repository.findByLoanApplicationId(fromApplicationId)
			.ifPresent(details -> this.repository.save(details.copyTo(toApplicationId)));
	}

	private LoanApplication find(long loanApplicationId) {
		return this.applications.findById(loanApplicationId)
			.orElseThrow(() -> new LoanApplicationNotFoundException(loanApplicationId));
	}

}
