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

	/** The list of applications leaves out Expired ones (LP-2 D-17). */
	List<LoanApplication> findByStatusNotOrderByIdAsc(LoanStatus status);

	/** The IDs of applications in one of the statuses, last changed at or before the cutoff, for expiry (D-16). */
	@Query("select a.id from LoanApplication a where a.status in :statuses and a.lastChangedAt <= :cutoff"
			+ " order by a.id")
	List<Long> findIdsDueToExpire(@Param("statuses") Collection<LoanStatus> statuses,
			@Param("cutoff") Instant cutoff);

	/** The Draft a Withdrawn application was reinstated as (D-8). */
	Optional<LoanApplication> findByReinstatedFromId(Long reinstatedFromId);

}
