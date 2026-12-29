package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.concurrent.atomic.AtomicBoolean;

import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.FinancialDetailsExamples;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.UserRole;
import com.example.loanportal.api.model.FinancialDetails;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.mapper.FinancialDetailsMapper;
import com.example.loanportal.loan.mapper.FinancialDetailsMapperImpl;
import com.example.loanportal.loan.mapper.LoanApplicationMapperImpl;
import com.example.loanportal.loan.service.ActionRequest;
import com.example.loanportal.loan.service.ApplicationExpiryJob;
import com.example.loanportal.loan.service.FinancialDetailsResult;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.loan.service.LoanWorkflow;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willAnswer;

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

	private static final FinancialDetails W1 = FinancialDetailsExamples.details(FinancialDetailsExamples.W1_ANSWER);

	private static final FinancialDetails W2 = FinancialDetailsExamples.details(FinancialDetailsExamples.W2);

	private static final FinancialDetails W12 = FinancialDetailsExamples.details(FinancialDetailsExamples.W12);

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Autowired
	private FinancialDetailsService service;

	/** The real mapper; only the test that replaces details during a read changes what it does. */
	@MockitoSpyBean
	private FinancialDetailsMapper mapper;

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

	/** A clock can give two changes the same time; the later one must still raise the version, or nothing stops it. */
	@ParameterizedTest(name = "LP-20 AC-6 Details recorded at the very time of the last change fail if someone else {0} meanwhile")
	@ValueSource(strings = { "submits", "records" })
	void changedMeanwhileAtTheSameTime(String other) {
		long id = draft(NOW);

		assertThatThrownBy(() -> whileAnotherTransactionCommits(id,
				other.equals("submits") ? () -> submit(id) : () -> record(id), () -> record(id)))
			.isInstanceOf(OptimisticLockingFailureException.class);

		// Only the other change is stored.
		boolean submitted = other.equals("submits");
		assertThat(application(id).getStatus()).isEqualTo(submitted ? LoanStatus.SUBMITTED : LoanStatus.DRAFT);
		assertThat(this.repository.findByLoanApplicationId(id).isPresent()).isEqualTo(!submitted);
	}

	@Test
	@DisplayName("LP-20 AC-14 Details read while they are replaced are all the old ones, never a mix of old and new")
	void replacedWhileBeingRead() {
		long id = draft(NOW.minus(Duration.ofDays(1)));
		record(id);
		AtomicBoolean replaced = new AtomicBoolean();
		// The read has loaded the details and not yet their lists when another transaction commits a replacement.
		willAnswer(call -> {
			if (replaced.compareAndSet(false, true)) {
				inSeparateTransaction(() -> this.service.replace(id, W12));
			}
			return call.callRealMethod();
		}).given(this.mapper).toResponse(any());

		FinancialDetails read = this.service.get(id);

		assertThat(replaced).isTrue();
		assertThat(read).isEqualTo(W1);
		assertThat(this.service.get(id)).as("read afterwards").isEqualTo(W12);
	}

	@Test
	@DisplayName("LP-20 TC-7.1 A Draft without financial details is submitted")
	void submitsWithoutDetails() {
		long id = draft(NOW.minus(Duration.ofDays(1)));

		submit(id);

		assertThat(application(id).getStatus()).isEqualTo(LoanStatus.SUBMITTED);
	}

	@Test
	@DisplayName("LP-20 TC-20.1 Reinstating copies W-1's details to the new Draft; changing them leaves the original's")
	void reinstatingCopiesTheDetails() {
		long original = draft(NOW.minus(Duration.ofDays(1)));
		record(original);
		submit(original);
		act(original, LoanAction.WITHDRAW);

		long reinstated = act(original, LoanAction.REINSTATE);

		assertThat(reinstated).isNotEqualTo(original);
		assertThat(this.service.get(reinstated)).isEqualTo(W1);

		FinancialDetailsResult replaced = this.service.replace(reinstated, W2);
		assertThat(replaced.created()).as("the copy counts as recorded, so this replaces it").isFalse();
		assertThat(this.service.get(reinstated)).isEqualTo(W2);
		assertThat(this.service.get(original)).isEqualTo(W1);
	}

	@Test
	@DisplayName("LP-20 TC-21.1 Reinstating an application without financial details makes a Draft without any")
	void reinstatingWithoutDetails() {
		long original = draft(NOW.minus(Duration.ofDays(1)));
		submit(original);
		act(original, LoanAction.WITHDRAW);

		long reinstated = act(original, LoanAction.REINSTATE);

		assertThat(application(reinstated).getStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(this.repository.findByLoanApplicationId(reinstated)).isEmpty();
	}

	/** Reads the application in one transaction, commits {@code other} in a second, then goes on with the first. */
	private void whileAnotherTransactionCommits(long id, Runnable other, Runnable first) {
		new TransactionTemplate(this.transactionManager).executeWithoutResult(status -> {
			assertThat(application(id).getStatus()).isEqualTo(LoanStatus.DRAFT);
			inSeparateTransaction(other);
			first.run();
		});
	}

	private void inSeparateTransaction(Runnable work) {
		TransactionTemplate separate = new TransactionTemplate(this.transactionManager);
		separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		separate.executeWithoutResult(status -> work.run());
	}

	private void record(long id) {
		this.service.replace(id, FinancialDetailsExamples.details(FinancialDetailsExamples.W1_REQUEST));
	}

	private void submit(long id) {
		act(id, LoanAction.SUBMIT);
	}

	/** @return the ID of the application in the answer, the new Draft for {@code REINSTATE} */
	private long act(long id, LoanAction action) {
		return this.applicationService.act(id, new ActionRequest(action, null, null, null, null), OFFICER)
			.application()
			.getId();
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
