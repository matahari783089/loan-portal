package com.example.loanportal.loan.repository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import com.example.loanportal.Caller;
import com.example.loanportal.CurrentUser;
import com.example.loanportal.LoanPortalProperties;
import com.example.loanportal.UserRole;
import com.example.loanportal.audit.entity.AuditEvent;
import com.example.loanportal.audit.repository.AuditEventRepository;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.mapper.FinancialDetailsMapperImpl;
import com.example.loanportal.loan.mapper.LoanApplicationMapperImpl;
import com.example.loanportal.loan.service.ActionRequest;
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
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

/**
 * LP-4 TC-19.2 (AC-19, D-16): the {@code STATUS_CHANGE} event is written in the status change's transaction, so when
 * its insert fails the change rolls back. The audit repository is a mock that throws; the rest is the application's
 * own, against PostgreSQL. The test runs without the test's transaction, so the service's own transaction really
 * commits or rolls back; the Draft is set up with the repositories' own transactions, which commit.
 * <p>
 * The 500 TC-19.2 expects is what an exception the service doesn't handle becomes (TC-5.4 in
 * {@code LoanPortalApplicationTests}); here, the failure reaching the caller is checked.
 */
@DataJpaTest
@Testcontainers
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({ LoanApplicationService.class, FinancialDetailsService.class, FinancialDetailsMapperImpl.class,
		LoanWorkflow.class, LoanApplicationMapperImpl.class, CurrentUser.class,
		AuditLog.class, StatusChangeAuditFailureRepositoryTest.Settings.class })
class StatusChangeAuditFailureRepositoryTest {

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

	@MockitoBean
	private AuditEventRepository auditEvents;

	@Test
	@DisplayName("LP-4 TC-19.2 When the audit insert fails, SUBMIT fails and the application is still a Draft with no new history row")
	void failedAuditInsertRollsBackTheChange() {
		LoanApplication draft = this.repository.save(new LoanApplication("Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, LoanStatus.DRAFT, NOW.minusSeconds(3600)));
		long id = draft.getId();
		this.history.save(LoanStatusChange.of(id, null, LoanStatus.DRAFT, StatusChangeAction.CREATE,
				ActorRole.APPLICANT, NOW.minusSeconds(3600)));
		DataAccessResourceFailureException failure = new DataAccessResourceFailureException(
				"LP-4 TC-19.2: the audit insert fails");
		given(this.auditEvents.save(any(AuditEvent.class))).willThrow(failure);

		Throwable thrown = catchThrowable(() -> this.service.act(id,
				new ActionRequest(LoanAction.SUBMIT, null, null, null, null),
				new Caller(EnumSet.of(UserRole.LENDING_OFFICER), "officer")));

		assertThat(thrown).as("the audit insert's failure reaches the caller").isNotNull();
		assertThat(causes(thrown)).as("the failure, or a cause of it").contains(failure);
		then(this.auditEvents).should().save(any(AuditEvent.class));
		assertThat(this.repository.findById(id).orElseThrow().getStatus()).isEqualTo(LoanStatus.DRAFT);
		assertThat(this.history.findByLoanApplicationIdOrderByIdAsc(id)).singleElement()
			.extracting(LoanStatusChange::getAction)
			.isEqualTo(StatusChangeAction.CREATE);
	}

	private static List<Throwable> causes(Throwable thrown) {
		List<Throwable> chain = new ArrayList<>();
		for (Throwable t = thrown; t != null && !chain.contains(t); t = t.getCause()) {
			chain.add(t);
		}
		return chain;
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
