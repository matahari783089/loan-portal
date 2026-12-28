package com.example.loanportal.loan.repository;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The V2 migration on a database that already holds applications (LP-2 AC-27, D-15). It migrates a fresh PostgreSQL
 * to V1, adds rows as the application stored them before LP-2, then runs the rest. Plain Flyway and JDBC, no Spring,
 * because the Spring tests always start from the latest schema. Docker must be running.
 */
@Testcontainers
class LoanApplicationMigrationTest {

	@Container
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

	@Test
	@DisplayName("LP-2 TC-27.1 V2 keeps existing applications: Approved becomes Credit approved, Rejected becomes Declined")
	void migratesExistingApplications() throws SQLException {
		flyway("1").migrate();
		try (Connection connection = connect(); Statement statement = connection.createStatement()) {
			statement.executeUpdate("""
					INSERT INTO loan_application (applicant_name, email, amount, term_months, status, created_at)
					VALUES ('Ada King', 'ada@example.com', 15000.00, 36, 'SUBMITTED', TIMESTAMP '2026-11-01 09:00:00'),
					    ('Grace Hopper', 'grace@example.com', 25000.00, 48, 'APPROVED', TIMESTAMP '2026-11-02 09:00:00'),
					    ('Alan Turing', 'alan@example.com', 35000.00, 60, 'REJECTED', TIMESTAMP '2026-11-03 09:00:00')
					""");
		}

		flyway(null).migrate();

		assertThat(rows("""
				SELECT a.status, a.version, a.last_changed_at = a.created_at, a.reinstated_from_id IS NULL,
				       h.from_status IS NULL, h.to_status, h.action, h.actor_role, h.reason_code
				FROM loan_application a JOIN loan_status_change h ON h.loan_application_id = a.id
				ORDER BY a.id
				""")).containsExactly(
				"SUBMITTED|0|t|t|t|SUBMITTED|MIGRATED|SYSTEM|null",
				"CREDIT_APPROVED|0|t|t|t|CREDIT_APPROVED|MIGRATED|SYSTEM|null",
				"DECLINED|0|t|t|t|DECLINED|MIGRATED|SYSTEM|MIGRATED");
	}

	private static Flyway flyway(String target) {
		var configuration = Flyway.configure()
			.dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
		return ((target != null) ? configuration.target(target) : configuration).load();
	}

	private static Connection connect() throws SQLException {
		return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
	}

	/** Each row as its columns joined by "|", as PostgreSQL returns them as text. */
	private static List<String> rows(String sql) throws SQLException {
		List<String> rows = new ArrayList<>();
		try (Connection connection = connect();
				Statement statement = connection.createStatement();
				ResultSet result = statement.executeQuery(sql)) {
			int columns = result.getMetaData().getColumnCount();
			while (result.next()) {
				List<String> values = new ArrayList<>();
				for (int column = 1; column <= columns; column++) {
					values.add(String.valueOf(result.getString(column)));
				}
				rows.add(String.join("|", values));
			}
		}
		return rows;
	}

}
