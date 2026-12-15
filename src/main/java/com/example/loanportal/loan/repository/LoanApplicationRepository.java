package com.example.loanportal.loan.repository;

import java.util.List;
import java.util.Optional;

import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;

import org.springframework.data.jpa.repository.JpaRepository;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {

	/** The list of applications leaves out Expired ones (LP-2 D-17). */
	List<LoanApplication> findByStatusNotOrderByIdAsc(LoanStatus status);

	/** The Draft a Withdrawn application was reinstated as (D-8). */
	Optional<LoanApplication> findByReinstatedFromId(Long reinstatedFromId);

}
