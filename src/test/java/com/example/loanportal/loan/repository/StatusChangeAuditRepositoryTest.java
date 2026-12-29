package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;

import javax.sql.DataSource;

import com.example.loanportal.CurrentUser;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.UserRole;
import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.api.model.StatusChange;
import com.example.loanportal.audit.entity.AuditEvent;
import com.example.loanportal.audit.entity.AuditEventType;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.mapper.FinancialDetailsMapperImpl;
import com.example.loanportal.loan.mapper.LoanApplicationMapperImpl;
import com.example.loanportal.loan.service.ApplicationExpiryJob;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.loan.service.LoanWorkflow;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/**
 * LP-4 part 2 test cases for who made each status change (AC-16, AC-17, D-13) and the audit log's events (AC-19,
 * AC-20, AC-24, D-15 to D-17), against PostgreSQL with the V3 migration, as {@link LoanApplicationRepositoryTest} runs it
 * (Docker must be running). The service, the workflow, the mapper, the expiry job, {@link CurrentUser} and
 * {@link AuditLog} are the application's own; the caller signs in through Spring Security's context, as the filter
 * chain leaves it. Nothing in the code reads {@code audit_event} or {@code changed_by}, so the tests read them with
 * SQL (D-15), after flushing, in the test's transaction.
 */
@DataJpaTest
@Testcontainers
@Import({ LoanApplicationService.class, FinancialDetailsService.class, FinancialDetailsMapperImpl.class,
		LoanWorkflow.class, LoanApplicationMapperImpl.class,
		ApplicationExpiryJob.class, CurrentUser.class, AuditLog.class, StatusChangeAuditRepositoryTest.Settings.class })
class StatusChangeAuditRepositoryTest {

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
	private AuditLog auditLog;

	@Autowired
	private TestEntityManager entityManager;

	@Autowired
	private PlatformTransactionManager transactions;

	private JdbcClient jdbc;

	@BeforeEach
	void setUp(@Autowired DataSource dataSource) {
		this.jdbc = JdbcClient.create(dataSource);
	}

	@AfterEach
	void signOut() {
		SecurityContextHolder.clearContext();
	}

	// ---- Who made the change (AC-16, AC-17) ----

	@Test
	@DisplayName("LP-4 TC-16.1 An officer's create and SUBMIT both store changedBy officer")
	void createAndSubmitRecordTheUsername() {
		signIn("officer", UserRole.LENDING_OFFICER);

		long id = createDraft();
		submit(id);

		assertThat(storedChanges(id)).extracting(Row::action, Row::changedBy)
			.containsExactly(tuple("CREATE", "officer"), tuple("SUBMIT", "officer"));
	}

	@Test
	@DisplayName("LP-4 TC-17.1 W-20 The expiry job's EXPIRE row has no changedBy, and the history leaves it out")
	void expiryRecordsNoUsername() {
		long id = draftLastChanged(NOW.minus(Duration.ofDays(30)));

		this.expiryJob.run();

		assertThat(storedChanges(id)).extracting(Row::action, Row::changedBy)
			.containsExactly(tuple("CREATE", null), tuple("EXPIRE", null));
		StatusChange expiry = this.service.history(id).getFirst();
		assertThat(expiry.getAction()).isEqualTo(com.example.loanportal.api.model.StatusChangeAction.EXPIRE);
		assertThat(expiry.getRole()).isEqualTo(com.example.loanportal.api.model.ActorRole.SYSTEM);
		assertThat(expiry.getChangedBy()).isNull();
	}

	@Test
	@DisplayName("LP-4 TC-17.2 A status change row written before V3, with changed_by empty, is read back without changedBy")
	void rowFromBeforeV3HasNoChangedBy() {
		long id = application(LoanStatus.SUBMITTED);
		insertChange(id, null, "SUBMITTED", "MIGRATED", "APPLICANT", null);
		signIn("assessor", UserRole.ASSESSOR);

		assertThat(this.service.history(id)).singleElement().satisfies(change -> {
			assertThat(change.getAction()).isEqualTo(com.example.loanportal.api.model.StatusChangeAction.MIGRATED);
			assertThat(change.getToStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.SUBMITTED);
			assertThat(change.getChangedBy()).isNull();
		});
	}

	@Test
	@DisplayName("LP-4 TC-17.3 The history gives changedBy officer on the officer's row and leaves it out on the expiry job's")
	void historyHasEachRowsUsername() {
		long id = application(LoanStatus.EXPIRED);
		insertChange(id, null, "DRAFT", "CREATE", "APPLICANT", "officer");
		insertChange(id, "DRAFT", "EXPIRED", "EXPIRE", "SYSTEM", null);

		assertThat(this.service.history(id)).extracting(change -> change.getAction().name(), StatusChange::getChangedBy)
			.containsExactly(tuple("EXPIRE", null), tuple("CREATE", "officer"));
	}

	@Test
	@DisplayName("LP-4 TC-17.4 An officer's created and submitted application's history: LP-2's fields, newest first, each by officer")
	void historyOfAnOfficersApplication() {
		signIn("officer", UserRole.LENDING_OFFICER);
		long id = createDraft();
		submit(id);
		this.entityManager.flush();
		this.entityManager.clear();

		List<StatusChange> changes = this.service.history(id);

		assertThat(changes).extracting(change -> change.getAction().name(), change -> nameOf(change.getFromStatus()),
				change -> change.getToStatus().name(), change -> change.getRole().name(), StatusChange::getChangedAt,
				StatusChange::getChangedBy)
			.containsExactly(
					tuple("SUBMIT", "DRAFT", "SUBMITTED", "APPLICANT", NOW.atOffset(ZoneOffset.UTC), "officer"),
					tuple("CREATE", null, "DRAFT", "APPLICANT", NOW.atOffset(ZoneOffset.UTC), "officer"));
	}

	// ---- Status change events (AC-19, D-16) ----

	@Test
	@DisplayName("LP-4 TC-19.1 W-15 A manager's APPROVE above the limit writes one STATUS_CHANGE event with the clock's instant")
	void approvalWritesAStatusChangeEvent() {
		long id = inAssessment("250000.01");
		signIn("manager", UserRole.MANAGER);

		this.service.perform(id,
				new com.example.loanportal.api.model.ActionRequest(com.example.loanportal.api.model.LoanAction.APPROVE));

		assertThat(events(id)).singleElement().satisfies(event -> {
			assertThat(event.eventType()).isEqualTo(AuditEventType.STATUS_CHANGE.name());
			assertThat(event.loanApplicationId()).isEqualTo(id);
			assertThat(event.action()).isEqualTo("APPROVE");
			assertThat(event.fromStatus()).isEqualTo("IN_ASSESSMENT");
			assertThat(event.toStatus()).isEqualTo("CREDIT_APPROVED");
			assertThat(event.username()).isEqualTo("manager");
			assertThat(event.occurredAt()).isEqualTo(NOW);
		});
	}

	@Test
	@DisplayName("LP-4 TC-19.3 An officer's create writes one STATUS_CHANGE event: CREATE, no status before, Draft, officer")
	void createWritesAStatusChangeEvent() {
		signIn("officer", UserRole.LENDING_OFFICER);

		long id = createDraft();

		assertThat(events(id)).singleElement().satisfies(event -> {
			assertThat(event.eventType()).isEqualTo(AuditEventType.STATUS_CHANGE.name());
			assertThat(event.loanApplicationId()).isEqualTo(id);
			assertThat(event.action()).isEqualTo("CREATE");
			assertThat(event.fromStatus()).isNull();
			assertThat(event.toStatus()).isEqualTo("DRAFT");
			assertThat(event.username()).isEqualTo("officer");
			assertThat(event.occurredAt()).isEqualTo(NOW);
		});
	}

	@Test
	@DisplayName("LP-4 TC-19.4 W-20 The expiry job writes one STATUS_CHANGE event: EXPIRE, Draft, Expired, no username")
	void expiryWritesAStatusChangeEventWithoutAUsername() {
		long id = draftLastChanged(NOW.minus(Duration.ofDays(30)));

		this.expiryJob.run();

		assertThat(events(id)).singleElement().satisfies(event -> {
			assertThat(event.eventType()).isEqualTo(AuditEventType.STATUS_CHANGE.name());
			assertThat(event.action()).isEqualTo("EXPIRE");
			assertThat(event.fromStatus()).isEqualTo("DRAFT");
			assertThat(event.toStatus()).isEqualTo("EXPIRED");
			assertThat(event.username()).isNull();
			assertThat(event.occurredAt()).isEqualTo(NOW);
		});
	}

	// ---- Refusal events (AC-20, D-17) ----

	/**
	 * Runs without the test's transaction, so the request's transaction really rolls back and the event is really
	 * committed, as in the app. The event's path is this test's own, so other tests' rows don't count.
	 */
	@Test
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	@DisplayName("LP-4 TC-20.2 An ACCESS_DENIED event is kept although the request's transaction rolls back")
	void refusalOutlivesTheRollback() {
		String path = "/api/loanApplications/2020/actions";

		new TransactionTemplate(this.transactions).executeWithoutResult(request -> {
			this.auditLog.recordRefusal(AuditEventType.ACCESS_DENIED, "officer", "POST", path,
					"Your role may not perform APPROVE");
			request.setRollbackOnly();
		});

		assertThat(this.jdbc.sql("SELECT * FROM audit_event WHERE path = ?").param(path).query(this::row).list())
			.singleElement()
			.satisfies(event -> {
				assertThat(event.eventType()).isEqualTo(AuditEventType.ACCESS_DENIED.name());
				assertThat(event.username()).isEqualTo("officer");
				assertThat(event.httpMethod()).isEqualTo("POST");
				assertThat(event.reason()).isEqualTo("Your role may not perform APPROVE");
				assertThat(event.occurredAt()).isEqualTo(NOW);
				assertThat(event.loanApplicationId()).isNull();
			});
	}

	// ---- Helpers ----

	/** Signs in as the filter chain would leave a caller: a token with the username and the roles' authorities. */
	private static void signIn(String username, UserRole... roles) {
		Jwt jwt = Jwt.withTokenValue("test-token")
			.header("alg", "RS256")
			.subject("sub-" + username)
			.claim("preferred_username", username)
			.build();
		SecurityContextHolder.getContext()
			.setAuthentication(new JwtAuthenticationToken(jwt,
					Arrays.stream(roles).map(role -> new SimpleGrantedAuthority(role.authority())).toList()));
	}

	private long createDraft() {
		return this.service
			.create(new LoanApplicationRequest("Ada King", "ada@example.com", new BigDecimal("25000.00"), 48))
			.getId();
	}

	private void submit(long id) {
		this.service.perform(id,
				new com.example.loanportal.api.model.ActionRequest(com.example.loanportal.api.model.LoanAction.SUBMIT));
	}

	/** An application in the status with no history, written directly, so no event is written for it. */
	private long application(LoanStatus status) {
		LoanApplication application = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, status, NOW.minus(Duration.ofDays(1))));
		this.entityManager.flush();
		return application.getId();
	}

	/** A Draft last changed at the time, with its CREATE row, written directly. */
	private long draftLastChanged(Instant at) {
		LoanApplication application = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, LoanStatus.DRAFT, at));
		this.history.save(LoanStatusChange.of(application.getId(), null, LoanStatus.DRAFT, StatusChangeAction.CREATE,
				ActorRole.APPLICANT, at));
		this.entityManager.flush();
		return application.getId();
	}

	/** An application in assessment for the amount, with the rows that took it there, written directly. */
	private long inAssessment(String amount) {
		Instant earlier = NOW.minus(Duration.ofDays(1));
		LoanApplication application = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal(amount), 48, LoanStatus.IN_ASSESSMENT, earlier));
		long id = application.getId();
		this.history.save(LoanStatusChange.of(id, null, LoanStatus.DRAFT, StatusChangeAction.CREATE,
				ActorRole.APPLICANT, earlier));
		this.history.save(LoanStatusChange.of(id, LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT,
				ActorRole.APPLICANT, earlier));
		this.history.save(LoanStatusChange.of(id, LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT,
				StatusChangeAction.START_ASSESSMENT, ActorRole.ASSESSOR, earlier));
		this.entityManager.flush();
		return id;
	}

	/** A history row written with SQL, as the migration or the app before V3 would have left it. */
	private void insertChange(long id, @Nullable String from, String to, String action, String role,
			@Nullable String changedBy) {
		this.jdbc.sql("""
				INSERT INTO loan_status_change
				    (loan_application_id, from_status, to_status, action, actor_role, changed_at, changed_by)
				VALUES (?, ?, ?, ?, ?, ?, ?)
				""")
			.params(id, from, to, action, role, NOW.atOffset(ZoneOffset.UTC), changedBy)
			.update();
	}

	/** The application's stored history rows, oldest first. */
	private List<Row> storedChanges(long id) {
		this.entityManager.flush();
		return this.jdbc.sql("SELECT action, changed_by FROM loan_status_change WHERE loan_application_id = ? ORDER BY id")
			.param(id)
			.query((rs, n) -> new Row(rs.getString("action"), rs.getString("changed_by")))
			.list();
	}

	/** The application's audit events, oldest first. */
	private List<Event> events(long id) {
		this.entityManager.flush();
		return this.jdbc.sql("SELECT * FROM audit_event WHERE loan_application_id = ? ORDER BY id")
			.param(id)
			.query(this::row)
			.list();
	}

	@Test
	@DisplayName("LP-4 TC-24.2 A change to a stored AuditEvent is never written: the row is unchanged after a flush")
	void immutableEventIsNeverUpdated() {
		signIn("officer", UserRole.LENDING_OFFICER);
		long id = createDraft();
		this.entityManager.flush();
		this.entityManager.clear();
		AuditEvent event = this.entityManager.getEntityManager()
			.createQuery("select e from AuditEvent e where e.loanApplicationId = :id", AuditEvent.class)
			.setParameter("id", id)
			.getSingleResult();

		// No code can change an event (no setters, D-15), so the test changes the managed entity's field directly.
		ReflectionTestUtils.setField(event, "toStatus", "SETTLED");
		assertThat(event.getToStatus()).as("the managed entity, changed").isEqualTo("SETTLED");
		this.entityManager.flush();

		assertThat(this.jdbc.sql("SELECT to_status FROM audit_event WHERE loan_application_id = ?")
			.param(id)
			.query(String.class)
			.single()).as("the stored row").isEqualTo("DRAFT");
	}

	private Event row(ResultSet rs, int rowNum) throws SQLException {
		return new Event(rs.getString("event_type"), rs.getString("username"), rs.getString("http_method"),
				rs.getString("path"), rs.getObject("loan_application_id", Long.class), rs.getString("action"),
				rs.getString("from_status"), rs.getString("to_status"), rs.getString("reason"),
				rs.getObject("occurred_at", OffsetDateTime.class).toInstant());
	}

	private static @Nullable String nameOf(@Nullable Enum<?> value) {
		return (value != null) ? value.name() : null;
	}

	record Row(String action, @Nullable String changedBy) {
	}

	record Event(String eventType, @Nullable String username, @Nullable String httpMethod, @Nullable String path,
			@Nullable Long loanApplicationId, @Nullable String action, @Nullable String fromStatus,
			@Nullable String toStatus, @Nullable String reason, Instant occurredAt) {
	}

	/** The fixed clock, and the {@code loanportal.*} settings, which the JPA slice doesn't load (LP-4 D-11). */
	@TestConfiguration(proxyBeanMethods = false)
	@EnableConfigurationProperties(LoanPortalProperties.class)
	static class Settings {

		@Bean
		Clock clock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}

	}

}
