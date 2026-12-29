package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.UserRole;
import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.ReasonCode;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.mapper.FinancialDetailsMapperImpl;
import com.example.loanportal.loan.mapper.LoanApplicationMapperImpl;
import com.example.loanportal.loan.service.ActionRequest;
import com.example.loanportal.loan.service.ApplicationExpiryJob;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.loan.service.LoanWorkflow;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the JPA slice against a real PostgreSQL started by Testcontainers. Docker must be
 * running. {@code @ServiceConnection} points the DataSource at the container, so the H2
 * database used elsewhere is not involved here.
 * <p>
 * The schema comes from the Flyway migrations, and Hibernate validates the entities against
 * it ({@code ddl-auto=validate} in application.properties), so this test also checks that the
 * migrations match the entities on PostgreSQL. Never {@code create-drop}: the cached Spring
 * context is closed at JVM exit, after {@code @Container} has already stopped Postgres, so a
 * drop at that point waits Hikari's 30s connection timeout and Surefire kills the fork.
 * <p>
 * The LP-2 tests also load the service, the workflow and the expiry job, so the history is written as the application
 * writes it.
 */
@DataJpaTest
@Testcontainers
@Import({ LoanApplicationService.class, FinancialDetailsService.class, FinancialDetailsMapperImpl.class,
		LoanWorkflow.class, LoanApplicationMapperImpl.class,
		ApplicationExpiryJob.class, CurrentUser.class, AuditLog.class, LoanApplicationRepositoryTest.FixedClock.class })
class LoanApplicationRepositoryTest {

	/** A caller whose roles cover every action, so these LP-2 tests run as before (LP-4 D-12). */
	private static final Caller EVERY_ROLE = new Caller(EnumSet.allOf(UserRole.class), "tester");

	private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Autowired
	private LoanApplicationRepository repository;

	@Autowired
	private LoanStatusChangeRepository history;

	@Autowired
	private LoanApplicationService service;

	@Autowired
	private ApplicationExpiryJob expiryJob;

	@Autowired
	private TestEntityManager entityManager;

	@Test
	void savesAndReadsBackLoanApplication() {
		Instant createdAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
		LoanApplication saved = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("15000.00"), 36, LoanStatus.SUBMITTED, createdAt));

		// Flush the insert to Postgres and drop the cached entity so findById really queries the database.
		this.entityManager.flush();
		this.entityManager.clear();

		LoanApplication found = this.repository.findById(saved.getId()).orElseThrow();
		assertThat(found.getId()).isNotNull();
		assertThat(found.getApplicantName()).isEqualTo("Ada King");
		assertThat(found.getEmail()).isEqualTo("ada@example.com");
		assertThat(found.getAmount()).isEqualByComparingTo("15000.00");
		assertThat(found.getTermMonths()).isEqualTo(36);
		assertThat(found.getStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(found.getCreatedAt()).isEqualTo(createdAt);
		assertThat(found.getLastChangedAt()).isEqualTo(createdAt);
		assertThat(found.getVersion()).isZero();
	}

	@Test
	@DisplayName("LP-2 TC-21.1 A change saved over a version another change already committed fails")
	void concurrentChangeFails() {
		LoanApplication application = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("15000.00"), 36, LoanStatus.IN_ASSESSMENT, NOW));
		this.entityManager.flush();
		// Another request commits a change first: the row's version moves on under this one.
		this.entityManager.getEntityManager()
			.createNativeQuery("UPDATE loan_application SET status = 'DECLINED', version = version + 1 WHERE id = ?1")
			.setParameter(1, application.getId())
			.executeUpdate();

		application.changeStatus(LoanStatus.CREDIT_APPROVED, NOW);

		assertThatThrownBy(() -> this.entityManager.flush()).isInstanceOf(OptimisticLockException.class);
	}

	@Test
	@DisplayName("LP-2 TC-32.4 Two status changes at the same instant are read back newest written first")
	void historyWithTheSameTimeIsNewestWrittenFirst() {
		long id = createDraft();
		this.service.act(id, request(LoanAction.SUBMIT), EVERY_ROLE);
		this.entityManager.flush();
		this.entityManager.clear();

		var rows = this.history.findByLoanApplicationIdOrderByIdDesc(id);

		assertThat(rows).extracting(LoanStatusChange::getChangedAt).containsOnly(NOW);
		assertThat(rows).extracting(LoanStatusChange::getAction).containsExactly(StatusChangeAction.SUBMIT,
				StatusChangeAction.CREATE);
	}

	@Test
	@DisplayName("LP-2 TC-25.1 W-2 writes one history row per status change, with the decline's code and text")
	void historyOfADecline() {
		long id = createDraft();
		this.service.act(id, request(LoanAction.SUBMIT), EVERY_ROLE);
		this.service.act(id, request(LoanAction.START_ASSESSMENT), EVERY_ROLE);
		this.service.act(id, new ActionRequest(LoanAction.DECLINE, ReasonCode.AFFORDABILITY, "Expenses exceed income",
				null, null), EVERY_ROLE);
		this.entityManager.flush();
		this.entityManager.clear();

		var rows = this.history.findByLoanApplicationIdOrderByIdAsc(id);

		assertThat(rows).extracting(LoanStatusChange::getAction).containsExactly(StatusChangeAction.CREATE,
				StatusChangeAction.SUBMIT, StatusChangeAction.START_ASSESSMENT, StatusChangeAction.DECLINE);
		assertThat(rows).extracting(LoanStatusChange::getFromStatus).containsExactly(null, LoanStatus.DRAFT,
				LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT);
		assertThat(rows).extracting(LoanStatusChange::getToStatus).containsExactly(LoanStatus.DRAFT,
				LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT, LoanStatus.DECLINED);
		assertThat(rows).extracting(LoanStatusChange::getActorRole).containsExactly(ActorRole.APPLICANT,
				ActorRole.APPLICANT, ActorRole.ASSESSOR, ActorRole.ASSESSOR);
		assertThat(rows).extracting(LoanStatusChange::getChangedAt).containsOnly(NOW);
		assertThat(rows.getLast().getReasonCode()).isEqualTo(ReasonCode.AFFORDABILITY);
		assertThat(rows.getLast().getReasonText()).isEqualTo("Expenses exceed income");
		assertThat(this.repository.findById(id).orElseThrow().getStatus()).isEqualTo(LoanStatus.DECLINED);
	}

	@Test
	@DisplayName("LP-2 TC-19.3 W-7 Reinstating expires the original and stores a Draft pointing back; again, the same one")
	void reinstate() {
		long id = createDraft();
		this.service.act(id, request(LoanAction.SUBMIT), EVERY_ROLE);
		this.service.act(id, new ActionRequest(LoanAction.WITHDRAW, ReasonCode.CHANGED_CIRCUMSTANCES, null, null,
				null), EVERY_ROLE);
		long draftId = this.service.act(id, request(LoanAction.REINSTATE), EVERY_ROLE).application().getId();
		long again = this.service.act(id, request(LoanAction.REINSTATE), EVERY_ROLE).application().getId();
		this.entityManager.flush();
		this.entityManager.clear();

		assertThat(again).isEqualTo(draftId);
		assertThat(this.repository.findById(id).orElseThrow().getStatus()).isEqualTo(LoanStatus.EXPIRED);
		LoanApplication draft = this.repository.findByReinstatedFromId(id).orElseThrow();
		assertThat(draft.getId()).isEqualTo(draftId);
		assertThat(draft.getStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(draft.getAmount()).isEqualByComparingTo("25000.00");
		assertThat(this.history.findByLoanApplicationIdOrderByIdAsc(draftId)).singleElement()
			.extracting(LoanStatusChange::getAction)
			.isEqualTo(StatusChangeAction.REINSTATE);
	}

	@Test
	@DisplayName("LP-2 TC-31.1 The list query, for every status but Expired, leaves out Expired applications")
	void listQueryLeavesOutExpired() {
		LoanApplication draft = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("15000.00"), 36, LoanStatus.DRAFT, NOW));
		this.repository.save(new LoanApplication("Grace Hopper", "grace@example.com", new BigDecimal("15000.00"), 36,
				LoanStatus.EXPIRED, NOW));

		assertThat(this.repository.findInStatuses(EnumSet.complementOf(EnumSet.of(LoanStatus.EXPIRED))))
			.containsExactly(draft);
	}

	@Test
	@DisplayName("LP-2 TC-34.1 The query for one status returns only the applications in that status")
	void statusQueryReturnsOnlyThatStatus() {
		this.repository.save(application("Ada King", LoanStatus.DRAFT));
		LoanApplication submitted = this.repository.save(application("Grace Hopper", LoanStatus.SUBMITTED));
		this.repository.save(application("Mary Somerville", LoanStatus.IN_ASSESSMENT));

		assertThat(this.repository.findInStatuses(EnumSet.of(LoanStatus.SUBMITTED))).containsExactly(submitted);
	}

	@Test
	@DisplayName("LP-2 TC-34.2 The query for one status lists newest first, like the list without a status")
	void statusQueryKeepsIdOrder() {
		LoanApplication first = this.repository.save(application("Ada King", LoanStatus.SUBMITTED));
		this.repository.save(application("Grace Hopper", LoanStatus.DRAFT));
		LoanApplication third = this.repository.save(application("Mary Somerville", LoanStatus.SUBMITTED));

		assertThat(this.repository.findInStatuses(EnumSet.of(LoanStatus.SUBMITTED))).containsExactly(third, first);
	}

	@Test
	@DisplayName("LP-2 TC-37.1 The list without a status is newest first")
	void listIsNewestFirst() {
		LoanApplication draft = this.repository.save(application("Ada King", LoanStatus.DRAFT));
		LoanApplication submitted = this.repository.save(application("Grace Hopper", LoanStatus.SUBMITTED));

		assertThat(this.repository.findInStatuses(EnumSet.complementOf(EnumSet.of(LoanStatus.EXPIRED))))
			.containsExactly(submitted, draft);
	}

	/**
	 * P-7 for every status but Expired, whose part is TC-36.1 in the service test: two applications in each of the 11
	 * statuses, saved in turn, so each status's applications are spread through the list.
	 */
	@Test
	@DisplayName("LP-2 P-7 For every status but Expired, the query for it is the list's applications in that status, in order")
	void statusQueryMatchesTheListForEveryStatus() {
		for (int round = 0; round < 2; round++) {
			for (LoanStatus status : LoanStatus.values()) {
				this.repository.save(application("Applicant " + round, status));
			}
		}
		List<LoanApplication> list = this.repository.findInStatuses(EnumSet.complementOf(EnumSet.of(LoanStatus.EXPIRED)));

		List<String> problems = new ArrayList<>();
		for (LoanStatus status : LoanStatus.values()) {
			if (status == LoanStatus.EXPIRED) {
				continue;
			}
			List<LoanApplication> expected = list.stream().filter(a -> a.getStatus() == status).toList();
			List<LoanApplication> actual = this.repository.findInStatuses(EnumSet.of(status));
			if (expected.size() != 2 || !actual.equals(expected)) {
				problems.add(status + ": expected " + expected.size() + " in id order, got " + actual.size());
			}
		}
		assertThat(problems).isEmpty();
	}

	@Test
	@DisplayName("LP-2 TC-28.1 The expiry job expires a Draft last changed 30 days ago, to the minute")
	void expiresADraftAfter30Days() {
		long id = saved(LoanStatus.DRAFT, NOW.minus(Duration.ofDays(30)));

		this.expiryJob.run();

		assertExpiredFrom(id, LoanStatus.DRAFT);
	}

	@Test
	@DisplayName("LP-2 TC-28.2 The expiry job leaves a Draft last changed 29 days and 23 hours ago")
	void leavesADraftBefore30Days() {
		long id = saved(LoanStatus.DRAFT, NOW.minus(Duration.ofDays(30)).plus(Duration.ofHours(1)));

		this.expiryJob.run();

		assertThat(statusOf(id)).isEqualTo(LoanStatus.DRAFT);
	}

	@Test
	@DisplayName("LP-2 TC-28.3 The expiry job leaves a Submitted application created 40 days ago")
	void leavesASubmittedApplication() {
		long id = saved(LoanStatus.SUBMITTED, NOW.minus(Duration.ofDays(40)));

		this.expiryJob.run();

		assertThat(statusOf(id)).isEqualTo(LoanStatus.SUBMITTED);
	}

	@Test
	@DisplayName("LP-2 TC-28.6 The expiry job expires an application withdrawn 30 days ago, created 60 days ago")
	void expiresAWithdrawnApplicationAfter30Days() {
		Instant withdrawnAt = NOW.minus(Duration.ofDays(30));
		long id = saved(LoanStatus.DRAFT, NOW.minus(Duration.ofDays(60)));
		this.repository.findById(id).orElseThrow().changeStatus(LoanStatus.WITHDRAWN, withdrawnAt);
		this.history.save(LoanStatusChange.of(id, LoanStatus.DRAFT, LoanStatus.WITHDRAWN, StatusChangeAction.WITHDRAW,
				ActorRole.APPLICANT, withdrawnAt));

		this.expiryJob.run();

		assertExpiredFrom(id, LoanStatus.WITHDRAWN);
	}

	/** An application in the given status, created at the given time, with its creation history row. */
	private static LoanApplication application(String name, LoanStatus status) {
		return new LoanApplication(name, "applicant@example.com", new BigDecimal("15000.00"), 36, status, NOW);
	}

	private long saved(LoanStatus status, Instant createdAt) {
		LoanApplication application = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, status, createdAt));
		this.history.save(LoanStatusChange.of(application.getId(), null, status, StatusChangeAction.CREATE,
				ActorRole.APPLICANT, createdAt));
		this.entityManager.flush();
		return application.getId();
	}

	private LoanStatus statusOf(long id) {
		this.entityManager.flush();
		this.entityManager.clear();
		return this.repository.findById(id).orElseThrow().getStatus();
	}

	private void assertExpiredFrom(long id, LoanStatus from) {
		assertThat(statusOf(id)).isEqualTo(LoanStatus.EXPIRED);
		assertThat(this.history.findByLoanApplicationIdOrderByIdAsc(id)).last().satisfies(row -> {
			assertThat(row.getFromStatus()).isEqualTo(from);
			assertThat(row.getAction()).isEqualTo(StatusChangeAction.EXPIRE);
			assertThat(row.getActorRole()).isEqualTo(ActorRole.SYSTEM);
			assertThat(row.getChangedAt()).isEqualTo(NOW);
		});
	}

	private long createDraft() {
		return this.service
			.create(new LoanApplicationRequest("Ada King", "ada@example.com", new BigDecimal("25000.00"), 48))
			.getId();
	}

	private static ActionRequest request(LoanAction action) {
		return new ActionRequest(action, null, null, null, null);
	}

	/** The fixed clock, and the {@code loanportal.*} settings, which the JPA slice doesn't load (LP-4 D-11). */
	@TestConfiguration(proxyBeanMethods = false)
	@EnableConfigurationProperties(LoanPortalProperties.class)
	static class FixedClock {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

	}

}
