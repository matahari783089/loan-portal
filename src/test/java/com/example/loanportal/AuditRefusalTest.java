package com.example.loanportal;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;

import com.example.loanportal.audit.entity.AuditEventType;
import com.example.loanportal.audit.service.AuditLog;
import com.example.loanportal.loan.exception.ActionNotPermittedException;
import com.example.loanportal.loan.exception.ApprovalLimitException;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LP-4 part 2 test cases for refused requests over HTTP (AC-14, AC-20 to AC-22, D-11, D-17): the 403 for the approval
 * limit, and the refusal event each 403 and rejected token writes through {@link AuditLog}, mocked here so the test
 * sees exactly what it is given. Every controller and the service are mocked; {@link CurrentUser} is the
 * application's, reading the caller from the token. Writing the event itself is
 * {@code StatusChangeAuditRepositoryTest}'s (TC-20.2); a failing write is {@link AuditFailureTest}'s (AC-23).
 */
@WebMvcTest
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class, RepaymentCalculator.class, CurrentUser.class })
class AuditRefusalTest {

	private static final String VALID_BODY = """
			{"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
			""";

	private static final String APPROVE = """
			{"action": "APPROVE"}
			""";

	private static final String ESTIMATE = "/api/repaymentEstimates?amount=25000&annualRate=6.5&termMonths=48";

	/** W-14's detail (D-11). */
	private static final String LIMIT_DETAIL = "Approving an application above 250000.00 needs the Manager role";

	/** The filter chain's fixed details (D-7), each a refusal's reason (D-17). */
	private static final String FORBIDDEN_DETAIL = "Your role may not use this endpoint";

	private static final String UNAUTHORIZED_DETAIL = "A valid bearer token is needed for this endpoint";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@MockitoBean
	private FinancialDetailsService financialDetailsService;

	@MockitoBean
	private AuditLog auditLog;

	// ---- The approval limit's 403 (AC-14) ----

	@Test
	@DisplayName("LP-4 TC-14.1 W-14 An assessor's APPROVE above the limit is a 403 problem detail with W-14's detail")
	void approvalAboveTheLimitIsForbidden() throws Exception {
		given(this.service.perform(eq(1L), any())).willThrow(new ApprovalLimitException(new BigDecimal("250000.00")));

		this.mvc
			.perform(post("/api/loanApplications/1/actions").with(caller("assessor", UserRole.ASSESSOR))
				.contentType(MediaType.APPLICATION_JSON)
				.content(APPROVE))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.title").value("Forbidden"))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.detail").value(LIMIT_DETAIL))
			.andExpect(jsonPath("$.managerLimit").doesNotExist());
	}

	// ---- ACCESS_DENIED (AC-20) ----

	@Test
	@DisplayName("LP-4 TC-20.1 An assessor's create, refused by the Access table, writes one ACCESS_DENIED event")
	void accessTableRefusalIsAudited() throws Exception {
		this.mvc
			.perform(post("/api/loanApplications").with(caller("assessor", UserRole.ASSESSOR))
				.contentType(MediaType.APPLICATION_JSON)
				.content(VALID_BODY))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.detail").value(FORBIDDEN_DETAIL));

		then(this.auditLog).should()
			.recordRefusal(AuditEventType.ACCESS_DENIED, "assessor", "POST", "/api/loanApplications", FORBIDDEN_DETAIL);
		then(this.auditLog).shouldHaveNoMoreInteractions();
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-20.2 W-7 A lending officer's APPROVE, refused by the action's role, writes one ACCESS_DENIED event with its detail")
	void actionRoleRefusalIsAudited() throws Exception {
		given(this.service.perform(eq(1L), any()))
			.willThrow(new ActionNotPermittedException(com.example.loanportal.loan.entity.LoanAction.APPROVE));

		String detail = this.mvc
			.perform(post("/api/loanApplications/1/actions").with(caller("officer", UserRole.LENDING_OFFICER))
				.contentType(MediaType.APPLICATION_JSON)
				.content(APPROVE))
			.andExpect(status().isForbidden())
			.andReturn()
			.getResponse()
			.getContentAsString();

		ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
		then(this.auditLog).should()
			.recordRefusal(eq(AuditEventType.ACCESS_DENIED), eq("officer"), eq("POST"),
					eq("/api/loanApplications/1/actions"), reason.capture());
		then(this.auditLog).shouldHaveNoMoreInteractions();
		assertThat(reason.getValue()).as("the reason is the problem detail's detail (D-17)").contains("APPROVE");
		assertThat(detail).as("the response's problem detail").contains("\"detail\":\"" + reason.getValue() + "\"");
	}

	@Test
	@DisplayName("LP-4 TC-20.3 W-14 An assessor's APPROVE above the limit writes one ACCESS_DENIED event with W-14's reason")
	void approvalLimitRefusalIsAudited() throws Exception {
		given(this.service.perform(eq(1L), any())).willThrow(new ApprovalLimitException(new BigDecimal("250000.00")));

		this.mvc
			.perform(post("/api/loanApplications/1/actions").with(caller("assessor", UserRole.ASSESSOR))
				.contentType(MediaType.APPLICATION_JSON)
				.content(APPROVE))
			.andExpect(status().isForbidden());

		then(this.auditLog).should()
			.recordRefusal(AuditEventType.ACCESS_DENIED, "assessor", "POST", "/api/loanApplications/1/actions",
					LIMIT_DETAIL);
		then(this.auditLog).shouldHaveNoMoreInteractions();
	}

	// ---- TOKEN_REJECTED (AC-21) ----

	@Test
	@DisplayName("LP-4 TC-21.1 W-18 The token x.y.z is a 401 and writes one TOKEN_REJECTED event: GET, the path, no username, nothing of the token")
	void rejectedTokenIsAudited() throws Exception {
		this.mvc.perform(get("/api/loanApplications").header(HttpHeaders.AUTHORIZATION, "Bearer x.y.z"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));

		ArgumentCaptor<String> username = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<String> method = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<String> path = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<String> reason = ArgumentCaptor.forClass(String.class);
		then(this.auditLog).should()
			.recordRefusal(eq(AuditEventType.TOKEN_REJECTED), username.capture(), method.capture(), path.capture(),
					reason.capture());
		then(this.auditLog).shouldHaveNoMoreInteractions();
		assertThat(username.getValue()).isNull();
		assertThat(method.getValue()).isEqualTo("GET");
		assertThat(path.getValue()).isEqualTo("/api/loanApplications");
		assertThat(reason.getValue()).isEqualTo(UNAUTHORIZED_DETAIL);
		assertThat(List.of(method.getValue(), path.getValue(), reason.getValue()))
			.as("no value holds the token")
			.noneMatch(value -> value.contains("x.y.z"));
		then(this.service).shouldHaveNoInteractions();
	}

	// ---- No token, no event (AC-22) ----

	@Test
	@DisplayName("LP-4 TC-22.1 W-19 The list without a token is a 401 and the public estimate a 200; neither writes an event")
	void requestsWithoutATokenAreNotAudited() throws Exception {
		this.mvc.perform(get("/api/loanApplications"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
		this.mvc.perform(get(ESTIMATE)).andExpect(status().isOk());

		then(this.auditLog).shouldHaveNoInteractions();
	}

	// ---- Helpers ----

	/** A token for the username, as Keycloak's {@code preferred_username}, with exactly these roles (D-3, D-13). */
	static RequestPostProcessor caller(String username, UserRole... roles) {
		return jwt().jwt(token -> token.subject("sub-" + username).claim("preferred_username", username))
			.authorities(Arrays.stream(roles)
				.<GrantedAuthority>map(role -> new SimpleGrantedAuthority(role.authority()))
				.toList());
	}

}
