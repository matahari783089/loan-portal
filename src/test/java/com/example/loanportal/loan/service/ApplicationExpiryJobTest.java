package com.example.loanportal.loan.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;

import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

/**
 * The expiry job with a mocked repository and service: it searches with the cutoff from its setting, and hands each
 * application to the service in turn (LP-2 D-16).
 */
@ExtendWith(MockitoExtension.class)
class ApplicationExpiryJobTest {

	private static final Instant NOW = Instant.parse("2026-12-15T02:00:00Z");

	private static final Instant CUTOFF = Instant.parse("2026-11-15T02:00:00Z");

	@Mock
	private LoanApplicationRepository repository;

	@Mock
	private LoanApplicationService service;

	private ApplicationExpiryJob job;

	@BeforeEach
	void setUp() {
		this.job = new ApplicationExpiryJob(this.repository, this.service, Clock.fixed(NOW, ZoneOffset.UTC), "P30D");
	}

	@Test
	@DisplayName("LP-2 TC-28.1 The job searches for Drafts and Withdrawn applications last changed 30 days or more ago")
	void searchesWithTheCutoffFromItsSetting() {
		given(this.repository.findIdsDueToExpire(Set.of(LoanStatus.DRAFT, LoanStatus.WITHDRAWN), CUTOFF))
			.willReturn(List.of(7L));

		this.job.run();

		then(this.service).should().expire(7L, CUTOFF);
	}

	@Test
	@DisplayName("D-16 One application that can't be expired doesn't stop the job expiring the others")
	void carriesOnAfterAFailure() {
		given(this.repository.findIdsDueToExpire(Set.of(LoanStatus.DRAFT, LoanStatus.WITHDRAWN), CUTOFF))
			.willReturn(List.of(7L, 8L, 9L));
		given(this.service.expire(8L, CUTOFF)).willThrow(new IllegalStateException("changed by another action"));

		this.job.run();

		then(this.service).should().expire(7L, CUTOFF);
		then(this.service).should().expire(9L, CUTOFF);
	}

}
