package com.example.loanportal.audit.repository;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import javax.sql.DataSource;

import com.example.loanportal.audit.entity.AuditEventType;
import com.example.loanportal.audit.service.AuditLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * LP-4 TC-23.3 (AC-23, D-17): a refusal whose audit insert fails in the database still doesn't throw. The
 * {@link AuditLog} is the application's own, with the application's transaction manager, against PostgreSQL, so the
 * new transaction it opens really begins, fails and rolls back; the web slices' tests (TC-23.1, TC-23.2) use a
 * transaction manager that does nothing. The {@code audit_event} table is renamed for the test, as it was renamed by
 * hand in task 15. The test runs without the test's transaction, as the filter chain records a refusal with none
 * open, and the renames commit at once.
 */
@DataJpaTest
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@ExtendWith(OutputCaptureExtension.class)
@Import({ AuditLog.class, AuditRefusalFailureRepositoryTest.Settings.class })
class AuditRefusalFailureRepositoryTest {

	private static final Instant NOW = Instant.parse("2026-12-15T09:00:00Z");

	private static final String REASON = "Your role may not use this endpoint";

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Autowired
	private AuditLog auditLog;

	@Autowired
	private DataSource dataSource;

	@Test
	@DisplayName("LP-4 TC-23.3 With audit_event missing, a refusal doesn't throw and is logged at ERROR with its type, method and path")
	void failedRefusalInsertDoesNotThrow(CapturedOutput output) {
		JdbcClient jdbc = JdbcClient.create(this.dataSource);
		jdbc.sql("ALTER TABLE audit_event RENAME TO audit_event_tc_23_3").update();
		try {
			assertThatCode(() -> this.auditLog.recordRefusal(AuditEventType.ACCESS_DENIED, "assessor", "POST",
					"/api/loanApplications", REASON))
				.as("the refusal's answer is unchanged")
				.doesNotThrowAnyException();
		}
		finally {
			jdbc.sql("ALTER TABLE audit_event_tc_23_3 RENAME TO audit_event").update();
		}

		assertThat(output.getOut().lines().filter(line -> line.contains("not recorded")))
			.singleElement()
			.satisfies(line -> {
				assertThat(line).contains("ERROR")
					.contains("Audit event ACCESS_DENIED for POST /api/loanApplications not recorded");
				assertThat(line).as("no username").doesNotContain("assessor");
			});
		assertThat(jdbc.sql("SELECT count(*) FROM audit_event").query(Long.class).single()).isZero();
	}

	/** The fixed clock {@link AuditLog} takes each event's time from. */
	@TestConfiguration(proxyBeanMethods = false)
	static class Settings {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

	}

}
