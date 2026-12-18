package com.example.loanportal.loan.repository;

import java.util.List;

import com.example.loanportal.loan.entity.LoanStatusChange;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanStatusChangeRepository extends JpaRepository<LoanStatusChange, Long> {

	/** An application's history, oldest first. */
	List<LoanStatusChange> findByLoanApplicationIdOrderByIdAsc(Long loanApplicationId);

	/** An application's history, newest first, as {@code GET /api/loanApplications/{id}/history} returns it (D-18). */
	List<LoanStatusChange> findByLoanApplicationIdOrderByIdDesc(Long loanApplicationId);

}
