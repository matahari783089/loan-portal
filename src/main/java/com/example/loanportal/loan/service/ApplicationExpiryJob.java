package com.example.loanportal.loan.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.example.loanportal.loan.repository.LoanApplicationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Expires abandoned applications once a day: each Draft or Withdrawn application last changed at least
 * {@code loanportal.expiry.after} ago (LP-2 AC-28, D-16). Each one is expired in its own transaction by
 * {@link LoanApplicationService#expire}, which checks it again, so one that fails or changed since the search
 * doesn't stop the others.
 */
@Component
public class ApplicationExpiryJob {

	private static final Logger log = LoggerFactory.getLogger(ApplicationExpiryJob.class);

	private final LoanApplicationRepository repository;

	private final LoanApplicationService service;

	private final Clock clock;

	private final Duration after;

	public ApplicationExpiryJob(LoanApplicationRepository repository, LoanApplicationService service, Clock clock,
			@Value("${loanportal.expiry.after}") String after) {
		this.repository = repository;
		this.service = service;
		this.clock = clock;
		this.after = Duration.parse(after);
	}

	@Scheduled(cron = "${loanportal.expiry.cron}", zone = "${loanportal.time-zone}")
	public void run() {
		Instant cutoff = Instant.now(this.clock).minus(this.after);
		List<Long> due = this.repository.findIdsDueToExpire(LoanApplicationService.STATUSES_THAT_EXPIRE, cutoff);
		int expired = 0;
		int failed = 0;
		for (Long id : due) {
			try {
				if (this.service.expire(id, cutoff)) {
					expired++;
				}
			}
			catch (RuntimeException ex) {
				failed++;
				log.warn("Loan application {} could not be expired", id, ex);
			}
		}
		log.info("Expiry job: {} due, {} expired, {} failed", due.size(), expired, failed);
	}

}
