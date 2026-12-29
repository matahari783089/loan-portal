package com.example.loanportal;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.api.model.LoanStatus;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LP-4 test cases for who may call each endpoint, over HTTP with every controller and the service mocked (D-5, D-7).
 * Where only the roles matter, the token comes from Spring Security's test support ({@code jwt()}); where the token
 * checks themselves matter, it is signed with the test key and checked by {@link TestTokens#decoder()}, on a clock
 * fixed at {@code 2026-12-22T00:00:00Z} (test-cases.md). Every endpoint against every role set is
 * {@link EndpointAccessPropertiesTest} (P-1).
 */
@WebMvcTest
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class, RepaymentCalculator.class })
class EndpointAccessTest {

	private static final String VALID_BODY = """
			{"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
			""";

	private static final String ESTIMATE = "/api/repaymentEstimates?amount=25000&annualRate=6.5&termMonths=48";

	/** W-12: expired 61 seconds before the clock, beyond the 60 seconds' allowance. */
	private static final Instant EXPIRED_AT = Instant.parse("2026-12-21T23:58:59Z");

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@MockitoBean
	private FinancialDetailsService financialDetailsService;

	// ---- No token (AC-1, AC-3) ----

	@Test
	@DisplayName("LP-4 TC-1.1 W-1 The list without a token is a 401 problem detail with WWW-Authenticate Bearer")
	void listWithoutTokenIsUnauthorized() throws Exception {
		expectProblem(this.mvc.perform(get("/api/loanApplications")), 401)
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-1.2 An action without a token is a 401 problem detail, and the service is never called")
	void actionWithoutTokenIsUnauthorized() throws Exception {
		expectProblem(this.mvc.perform(post("/api/loanApplications/1/actions").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"action": "SUBMIT"}
					""")), 401)
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-1.3 A path that isn't in the Access table, without a token, is a 401 problem detail")
	void unknownPathWithoutTokenIsUnauthorized() throws Exception {
		expectProblem(this.mvc.perform(get("/api/anything")), 401)
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
	}

	@Test
	@DisplayName("LP-4 TC-3.1 W-2 The repayment estimate without a token answers 200 with monthlyRepayment 592.87")
	void estimateWithoutTokenIsPublic() throws Exception {
		// The number is checked as JSON text: jsonPath would read it as a double (LP-3 D-5).
		this.mvc.perform(get(ESTIMATE))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(content().string(containsString("\"monthlyRepayment\":592.87")));
	}

	// ---- A token the decoder rejects (AC-2, AC-12) ----

	@Test
	@DisplayName("LP-4 TC-2.7 A rejected token is a 401 problem detail with Bearer error=\"invalid_token\", not echoing it")
	void rejectedTokenIsUnauthorized() throws Exception {
		String token = TestTokens.sign(TestTokens.validClaims("LENDING_OFFICER"), TestTokens.newKeyPair());

		expectProblem(this.mvc.perform(get("/api/loanApplications").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)),
				401)
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""))
			.andExpect(content().string(not(containsString(token))));
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-2.8 W-12 An expired token is a 401 that doesn't contain the token, its expiry or \"expired\"")
	void expiredTokenIsNotDescribed() throws Exception {
		String token = TestTokens.sign(TestTokens.claimsExpiringAt(EXPIRED_AT, "LENDING_OFFICER"));

		MockHttpServletResponse response = this.mvc
			.perform(get("/api/loanApplications").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isUnauthorized())
			.andReturn()
			.getResponse();

		String header = Objects.toString(response.getHeader(HttpHeaders.WWW_AUTHENTICATE), "");
		String body = response.getContentAsString();
		for (String text : List.of(header, body)) {
			assertThat(text).doesNotContain(token)
				.doesNotContain("2026-12-21T23:58:59")
				.doesNotContain(String.valueOf(EXPIRED_AT.getEpochSecond()))
				.doesNotContainIgnoringCase("expired");
		}
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-12.1 The public repayment estimate with W-12's expired token is a 401 with Bearer error=\"invalid_token\"")
	void estimateWithRejectedTokenIsUnauthorized() throws Exception {
		String token = TestTokens.sign(TestTokens.claimsExpiringAt(EXPIRED_AT));

		expectProblem(this.mvc.perform(get(ESTIMATE).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)), 401)
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\""));
	}

	// ---- Roles (AC-4, AC-5, AC-6, AC-10) ----

	@Test
	@DisplayName("LP-4 TC-4.1 W-4 An assessor creating an application is a 403 problem detail, and the service is never called")
	void assessorCannotCreate() throws Exception {
		expectProblem(this.mvc.perform(post("/api/loanApplications").with(roles(UserRole.ASSESSOR))
			.contentType(MediaType.APPLICATION_JSON)
			.content(VALID_BODY)), 403);
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-4.2 W-6 A read-only caller asking to WITHDRAW is a 403 problem detail, and the service is never called")
	void readOnlyCannotPerformAnAction() throws Exception {
		expectProblem(this.mvc.perform(post("/api/loanApplications/1/actions").with(roles(UserRole.READ_ONLY))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"action": "WITHDRAW"}
					""")), 403);
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-4.3 A read-only caller reading the history is a 403 problem detail")
	void readOnlyCannotReadHistory() throws Exception {
		expectProblem(this.mvc.perform(get("/api/loanApplications/1/history").with(roles(UserRole.READ_ONLY))), 403);
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-5.1 W-3 A lending officer creating an application answers 201, and the service creates it")
	void lendingOfficerCreates() throws Exception {
		given(this.service.create(any())).willReturn(response(1L, LoanStatus.DRAFT));

		this.mvc
			.perform(post("/api/loanApplications").with(roles(UserRole.LENDING_OFFICER))
				.contentType(MediaType.APPLICATION_JSON)
				.content(VALID_BODY))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("DRAFT"));
		then(this.service).should().create(any());
	}

	@Test
	@DisplayName("LP-4 TC-5.2 W-5 A read-only caller reading an application answers 200")
	void readOnlyReadsAnApplication() throws Exception {
		given(this.service.get(1L)).willReturn(response(1L, LoanStatus.SUBMITTED));

		this.mvc.perform(get("/api/loanApplications/1").with(roles(UserRole.READ_ONLY)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(1));
		then(this.service).should().get(1L);
	}

	@Test
	@DisplayName("LP-4 TC-5.3 A manager listing an application's actions answers 200")
	void managerListsActions() throws Exception {
		given(this.service.availableActions(1L)).willReturn(List.of());

		this.mvc.perform(get("/api/loanApplications/1/actions").with(roles(UserRole.MANAGER)))
			.andExpect(status().isOk());
		then(this.service).should().availableActions(1L);
	}

	@Test
	@DisplayName("LP-4 TC-6.1 A manager's DELETE of an application is a 403 problem detail, before any controller")
	void deleteIsDeniedByDefault() throws Exception {
		expectProblem(this.mvc.perform(delete("/api/loanApplications/1").with(roles(UserRole.MANAGER))), 403);
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-10.2 With a valid token without realm_access, the list is a 403 problem detail")
	void tokenWithoutRolesIsForbidden() throws Exception {
		String token = TestTokens.sign(TestTokens.validClaims());

		expectProblem(this.mvc.perform(get("/api/loanApplications").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)),
				403);
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-4 TC-10.3 A signed token with realm roles READ_ONLY and offline_access reads an application: 200")
	void signedTokenRolesReachTheFilterChain() throws Exception {
		// A real token through the real decoder and role converter, not jwt().authorities(...): without
		// .jwtAuthenticationConverter(...) in SecurityConfiguration, Spring's default converter would give only
		// SCOPE_ authorities, no ROLE_READ_ONLY, and this request would be a 403.
		given(this.service.get(1L)).willReturn(response(1L, LoanStatus.SUBMITTED));
		String token = TestTokens.sign(TestTokens.validClaims("READ_ONLY", "offline_access"));

		this.mvc.perform(get("/api/loanApplications/1").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(1));
		then(this.service).should().get(1L);
	}

	// ---- A request to /error itself (AC-5, D-5) ----

	@Test
	@DisplayName("LP-4 TC-5.5 GET /error called directly without a token is a 401 problem detail: only error dispatches are let through")
	void errorPageWithoutTokenIsUnauthorized() throws Exception {
		expectProblem(this.mvc.perform(get("/error").with(requestDispatch())), 401)
			.andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"));
	}

	@Test
	@DisplayName("LP-4 TC-5.5 GET /error called directly with a valid READ_ONLY token is a 403 problem detail")
	void errorPageWithReadOnlyTokenIsForbidden() throws Exception {
		String token = TestTokens.sign(TestTokens.validClaims("READ_ONLY"));

		expectProblem(this.mvc.perform(get("/error").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
			.with(requestDispatch())), 403);
	}

	// ---- Helpers ----

	/**
	 * Checks that the request reaches the filter chain as a REQUEST dispatch, as a client's call to {@code /error}
	 * does, not as the container's ERROR dispatch that D-5 lets through (TC-5.5).
	 */
	private static RequestPostProcessor requestDispatch() {
		return request -> {
			assertThat(request.getDispatcherType()).isEqualTo(DispatcherType.REQUEST);
			return request;
		};
	}

	/** A token with exactly these roles, as the role converter would give them (D-3). */
	static RequestPostProcessor roles(UserRole... roles) {
		return jwt()
			.authorities(Arrays.stream(roles)
				.<GrantedAuthority>map(role -> new SimpleGrantedAuthority(role.authority()))
				.toList());
	}

	/**
	 * A problem detail (D-7) with the status in the header and the body, {@code type} {@code about:blank}, the status's
	 * reason phrase as {@code title}, and the fixed {@code detail} for a 401 or a 403 (code review of PR #43).
	 */
	private static ResultActions expectProblem(ResultActions result, int status) throws Exception {
		return result.andExpect(status().is(status))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(status))
			.andExpect(jsonPath("$.type").value("about:blank"))
			.andExpect(jsonPath("$.title").value((status == 401) ? "Unauthorized" : "Forbidden"))
			.andExpect(jsonPath("$.detail").value((status == 401) ? "A valid bearer token is needed for this endpoint"
					: "Your role may not use this endpoint"));
	}

	private static LoanApplicationResponse response(long id, LoanStatus status) {
		return new LoanApplicationResponse(id, "Ada King", "ada@example.com", new BigDecimal("25000.00"), 48, status,
				OffsetDateTime.parse("2026-12-22T00:00:00Z"));
	}

}
