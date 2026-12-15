package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;

import static org.assertj.core.api.Assertions.assertThat;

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
 */
@DataJpaTest
@Testcontainers
class LoanApplicationRepositoryTest {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Autowired
	private LoanApplicationRepository repository;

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
	}

}
