package com.example.loanportal;

import java.math.BigDecimal;
import java.util.List;

import com.example.loanportal.audit.entity.AuditEvent;
import com.example.loanportal.audit.repository.AuditEventRepository;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.exception.ActionNotPermittedException;
import com.example.loanportal.loan.exception.ApprovalLimitException;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static com.example.loanportal.AuditRefusalTest.caller;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.times;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LP-4 AC-23 (D-17): when writing a refusal event fails, the request still gets the 401 or 403 it would have, and
 * the failure is logged at ERROR without the token or the username. {@link AuditLog} is the application's; its
 * repository is a mock whose insert fails. Every controller and the service are mocked.
 */
@WebMvcTest
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class, RepaymentCalculator.class, CurrentUser.class,
		AuditLog.class })
@ExtendWith(OutputCaptureExtension.class)
class AuditFailureTest {

	private static final String APPROVE = """
			{"action": "APPROVE"}
			""";

	/** A username that appears nowhere else, so the log can be searched for it. */
	private static final String USERNAME = "tc23-caller";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@MockitoBean
	private FinancialDetailsService financialDetailsService;

	@MockitoBean
	private AuditEventRepository repository;

	@BeforeEach
	void insertFails() {
		given(this.repository.save(any(AuditEvent.class)))
			.willThrow(new DataAccessResourceFailureException("AC-23: the audit insert fails"));
	}

	@Test
	@DisplayName("LP-4 TC-23.1 With the audit insert failing, a 403 by the Access table and a rejected token still answer 403 and 401, logged at ERROR")
	void refusalsAreAnsweredWhenTheInsertFails(CapturedOutput output) throws Exception {
		this.mvc
			.perform(post("/api/loanApplications").with(caller(USERNAME, UserRole.ASSESSOR))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
						"""))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.detail").value("Your role may not use this endpoint"));
		this.mvc.perform(get("/api/loanApplications").header(HttpHeaders.AUTHORIZATION, "Bearer x.y.z"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value("A valid bearer token is needed for this endpoint"));

		then(this.repository).should(times(2)).save(any(AuditEvent.class));
		List<String> errors = output.getAll().lines().filter(line -> line.contains("ERROR")).toList();
		assertThat(errors).as("an ERROR line for each failed event, naming its type (D-17)")
			.anyMatch(line -> line.contains("ACCESS_DENIED"))
			.anyMatch(line -> line.contains("TOKEN_REJECTED"));
		assertThat(output.getAll()).as("the log").doesNotContain("x.y.z").doesNotContain(USERNAME);
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-23.2 With the audit insert failing, APPROVE as a lending officer and above the limit as an assessor still answer each 403")
	void serviceRefusalsAreAnsweredWhenTheInsertFails() throws Exception {
		given(this.service.perform(eq(1L), any()))
			.willThrow(new ActionNotPermittedException(com.example.loanportal.loan.entity.LoanAction.APPROVE));
		given(this.service.perform(eq(2L), any())).willThrow(new ApprovalLimitException(new BigDecimal("250000.00")));

		this.mvc
			.perform(post("/api/loanApplications/1/actions").with(caller(USERNAME, UserRole.LENDING_OFFICER))
				.contentType(MediaType.APPLICATION_JSON)
				.content(APPROVE))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.detail").value(containsString("APPROVE")));
		this.mvc
			.perform(post("/api/loanApplications/2/actions").with(caller(USERNAME, UserRole.ASSESSOR))
				.contentType(MediaType.APPLICATION_JSON)
				.content(APPROVE))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.detail").value("Approving an application above 250000.00 needs the Manager role"));

		then(this.repository).should(times(2)).save(any(AuditEvent.class));
	}

}
