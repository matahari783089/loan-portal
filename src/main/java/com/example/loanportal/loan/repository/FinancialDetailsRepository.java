package com.example.loanportal.loan.repository;

import java.util.Optional;

import com.example.loanportal.loan.entity.FinancialDetails;

import org.springframework.data.jpa.repository.JpaRepository;

public interface FinancialDetailsRepository extends JpaRepository<FinancialDetails, Long> {

	/** An application has at most one set of financial details (LP-20 D-2). */
	Optional<FinancialDetails> findByLoanApplicationId(Long loanApplicationId);

}
