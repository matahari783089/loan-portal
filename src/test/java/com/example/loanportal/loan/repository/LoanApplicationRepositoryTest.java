package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.ReasonCode;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.mapper.LoanApplicationMapperImpl;
import com.example.loanportal.loan.service.ActionRequest;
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
 * The LP-2 tests also load the service and the workflow, so the history is written as the application writes it.
 */
@DataJpaTest
@Testcontainers
@Import({ LoanApplicationService.class, LoanWorkflow.class, LoanApplicationMapperImpl.class,
		LoanApplicationRepositoryTest.FixedClock.class })
class LoanApplicationRepositoryTest {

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
	@DisplayName("TC-21.1 A change saved over a version another change already committed fails")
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
	@DisplayName("TC-25.1 W-2 writes one history row per status change, with the decline's code and text")
	void historyOfADecline() {
		long id = createDraft();
		this.service.act(id, request(LoanAction.SUBMIT));
		this.service.act(id, request(LoanAction.START_ASSESSMENT));
		this.service.act(id, new ActionRequest(LoanAction.DECLINE, ReasonCode.AFFORDABILITY, "Expenses exceed income",
				null, null));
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
	@DisplayName("TC-19.3 W-7 Reinstating expires the original and stores a Draft pointing back; again, the same one")
	void reinstate() {
		long id = createDraft();
		this.service.act(id, request(LoanAction.SUBMIT));
		this.service.act(id, new ActionRequest(LoanAction.WITHDRAW, ReasonCode.CHANGED_CIRCUMSTANCES, null, null,
				null));
		long draftId = this.service.act(id, request(LoanAction.REINSTATE)).application().getId();
		long again = this.service.act(id, request(LoanAction.REINSTATE)).application().getId();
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
	@DisplayName("TC-31.1 The list query leaves out Expired applications")
	void listQueryLeavesOutExpired() {
		LoanApplication draft = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("15000.00"), 36, LoanStatus.DRAFT, NOW));
		this.repository.save(new LoanApplication("Grace Hopper", "grace@example.com", new BigDecimal("15000.00"), 36,
				LoanStatus.EXPIRED, NOW));

		assertThat(this.repository.findByStatusNotOrderByIdAsc(LoanStatus.EXPIRED)).containsExactly(draft);
	}

	private long createDraft() {
		return this.service
			.create(new LoanApplicationRequest("Ada King", "ada@example.com", new BigDecimal("25000.00"), 48))
			.getId();
	}

	private static ActionRequest request(LoanAction action) {
		return new ActionRequest(action, null, null, null, null);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedClock {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

	}

}
