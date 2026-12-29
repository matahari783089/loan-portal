package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;

import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.FinancialDetailsExamples;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.UserRole;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.mapper.FinancialDetailsMapperImpl;
import com.example.loanportal.loan.mapper.LoanApplicationMapperImpl;
import com.example.loanportal.loan.service.ActionRequest;
import com.example.loanportal.loan.service.ApplicationExpiryJob;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.loan.service.LoanWorkflow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Recording financial details beside the other changes to an application, on a real PostgreSQL (LP-20 D-3). The tests
 * run without a transaction of their own, so each change commits as it does in the application, and two can overlap;
 * each test uses its own application. Docker must be running.
 */
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers
@Import({ FinancialDetailsService.class, FinancialDetailsMapperImpl.class, LoanApplicationService.class,
		LoanWorkflow.class, LoanApplicationMapperImpl.class, CurrentUser.class, AuditLog.class,
		FinancialDetailsServiceRepositoryTest.FixedClock.class })
class FinancialDetailsServiceRepositoryTest {

	private static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");

	private static final Caller OFFICER = new Caller(EnumSet.of(UserRole.LENDING_OFFICER), "tester");

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Autowired
	private FinancialDetailsService service;

	@Autowired
	private LoanApplicationService applicationService;

	@Autowired
	private LoanApplicationRepository applications;

	@Autowired
	private FinancialDetailsRepository repository;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	@DisplayName("LP-20 TC-5.1 Recording details counts as a change, so the Draft isn't expired 2 days later")
	void recordingRestartsTheExpiryPeriod() {
		long recorded = draft(NOW.minus(Duration.ofDays(29)));
		long untouched = draft(NOW.minus(Duration.ofDays(29)));

		record(recorded);
		new ApplicationExpiryJob(this.applications, this.applicationService,
				Clock.fixed(NOW.plus(Duration.ofDays(2)), ZoneOffset.UTC), "P30D")
			.run();

		assertThat(application(recorded).getLastChangedAt()).isEqualTo(NOW);
		assertThat(application(recorded).getStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(application(untouched).getStatus()).as("the same Draft without details").isEqualTo(LoanStatus.EXPIRED);
	}

	@Test
	@DisplayName("LP-20 TC-6.1 Details recorded while someone else submits the application fail, and none are stored")
	void submittedMeanwhile() {
		long id = draft(NOW.minus(Duration.ofDays(1)));

		assertThatThrownBy(() -> whileAnotherTransactionCommits(id, () -> submit(id), () -> record(id)))
			.isInstanceOf(OptimisticLockingFailureException.class);

		assertThat(application(id).getStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(this.repository.findByLoanApplicationId(id)).isEmpty();
	}

	@Test
	@DisplayName("LP-20 TC-6.2 Of two first recordings at once, one succeeds and the other fails as a concurrent change")
	void recordedTwiceAtOnce() {
		long id = draft(NOW.minus(Duration.ofDays(1)));

		assertThatThrownBy(() -> whileAnotherTransactionCommits(id, () -> record(id), () -> record(id)))
			.isInstanceOf(OptimisticLockingFailureException.class);

		assertThat(this.repository.findByLoanApplicationId(id)).isPresent();
	}

	@Test
	@DisplayName("LP-20 TC-7.1 A Draft without financial details is submitted")
	void submitsWithoutDetails() {
		long id = draft(NOW.minus(Duration.ofDays(1)));

		submit(id);

		assertThat(application(id).getStatus()).isEqualTo(LoanStatus.SUBMITTED);
	}

	/** Reads the application in one transaction, commits {@code other} in a second, then goes on with the first. */
	private void whileAnotherTransactionCommits(long id, Runnable other, Runnable first) {
		TransactionTemplate separate = new TransactionTemplate(this.transactionManager);
		separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		new TransactionTemplate(this.transactionManager).executeWithoutResult(status -> {
			assertThat(application(id).getStatus()).isEqualTo(LoanStatus.DRAFT);
			separate.executeWithoutResult(inner -> other.run());
			first.run();
		});
	}

	private void record(long id) {
		this.service.replace(id, FinancialDetailsExamples.details(FinancialDetailsExamples.W1_REQUEST));
	}

	private void submit(long id) {
		this.applicationService.act(id, new ActionRequest(LoanAction.SUBMIT, null, null, null, null), OFFICER);
	}

	private LoanApplication application(long id) {
		return this.applications.findById(id).orElseThrow();
	}

	private long draft(Instant createdAt) {
		return this.applications.save(new LoanApplication("Ada King", "ada@example.com", new BigDecimal("15000.00"), 36,
				LoanStatus.DRAFT, createdAt)).getId();
	}

	/** The fixed clock, and the {@code loanportal.*} settings, which the JPA slice doesn't load. */
	@TestConfiguration(proxyBeanMethods = false)
	@EnableConfigurationProperties(LoanPortalProperties.class)
	static class FixedClock {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

	}

}
