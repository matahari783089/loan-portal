package com.example.loanportal.loan.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LoanApplicationRepository extends JpaRepository<LoanApplication, Long> {

	/**
	 * The applications in one of the statuses, newest first by id: the list of loan applications, with or without a
	 * status (LP-2 D-17, D-19, AC-37). The service picks the statuses.
	 */
	@Query("select a from LoanApplication a where a.status in :statuses order by a.id desc")
	List<LoanApplication> findInStatuses(@Param("statuses") Collection<LoanStatus> statuses);

	/** The IDs of applications in one of the statuses, last changed at or before the cutoff, for expiry (D-16). */
	@Query("select a.id from LoanApplication a where a.status in :statuses and a.lastChangedAt <= :cutoff"
			+ " order by a.id desc")
	List<Long> findIdsDueToExpire(@Param("statuses") Collection<LoanStatus> statuses,
			@Param("cutoff") Instant cutoff);

	/** The Draft a Withdrawn application was reinstated as (D-8). */
	Optional<LoanApplication> findByReinstatedFromId(Long reinstatedFromId);

}
