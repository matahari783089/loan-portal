package com.example.loanportal;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.api.model.LoanStatus;
import com.example.loanportal.loan.service.ActionResult;
import com.example.loanportal.loan.service.FinancialDetailsResult;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static com.example.loanportal.UserRole.ASSESSOR;
import static com.example.loanportal.UserRole.LENDING_OFFICER;
import static com.example.loanportal.UserRole.MANAGER;
import static com.example.loanportal.UserRole.READ_ONLY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * Property P-1 from {@code docs/specs/LP-4-roles/test-cases.md} (AC-1, AC-4, AC-5, AC-9): every endpoint in the
 * "Access" table, against every set of the four roles (all 16, including none) and against no token at all. The
 * cases are finite, so every one is checked; a failure names the shortest one (no token first, then the fewest
 * roles) and lists the rest.
 * <p>
 * "Let through" means the controller answers as it does for an allowed caller, with the service mocked; refused
 * means 401 without a token and 403 with one, each as a problem detail.
 */
@WebMvcTest
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class, RepaymentCalculator.class })
class EndpointAccessPropertiesTest {

	private static final String VALID_BODY = """
			{"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
			""";

	/** The spec's "Access" table, written out again so the test doesn't trust SecurityConfiguration's. */
	private static final List<Endpoint> ACCESS = List.of(
			new Endpoint("GET /api/loanApplications", () -> get("/api/loanApplications"), 200,
					EnumSet.of(LENDING_OFFICER, ASSESSOR, MANAGER, READ_ONLY)),
			new Endpoint("POST /api/loanApplications",
					() -> post("/api/loanApplications").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY),
					201, EnumSet.of(LENDING_OFFICER)),
			new Endpoint("GET /api/loanApplications/{id}", () -> get("/api/loanApplications/1"), 200,
					EnumSet.of(LENDING_OFFICER, ASSESSOR, MANAGER, READ_ONLY)),
			new Endpoint("PUT /api/loanApplications/{id}",
					() -> put("/api/loanApplications/1").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY),
					200, EnumSet.of(LENDING_OFFICER)),
			new Endpoint("GET /api/loanApplications/{id}/actions", () -> get("/api/loanApplications/1/actions"), 200,
					EnumSet.of(LENDING_OFFICER, ASSESSOR, MANAGER)),
			new Endpoint("POST /api/loanApplications/{id}/actions",
					() -> post("/api/loanApplications/1/actions").contentType(MediaType.APPLICATION_JSON)
						.content("""
								{"action": "SUBMIT"}
								"""),
					200, EnumSet.of(LENDING_OFFICER, ASSESSOR, MANAGER)),
			new Endpoint("GET /api/loanApplications/{id}/history", () -> get("/api/loanApplications/1/history"), 200,
					EnumSet.of(LENDING_OFFICER, ASSESSOR, MANAGER)),
			new Endpoint("GET /api/loanApplications/{id}/financialDetails",
					() -> get("/api/loanApplications/1/financialDetails"), 200,
					EnumSet.of(LENDING_OFFICER, ASSESSOR, MANAGER, READ_ONLY)),
			new Endpoint("PUT /api/loanApplications/{id}/financialDetails",
					() -> put("/api/loanApplications/1/financialDetails").contentType(MediaType.APPLICATION_JSON)
						.content(FinancialDetailsExamples.W1_REQUEST),
					200, EnumSet.of(LENDING_OFFICER)),
			new Endpoint("GET /api/repaymentEstimates",
					() -> get("/api/repaymentEstimates?amount=25000&annualRate=6.5&termMonths=48"), 200, null));

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@MockitoBean
	private FinancialDetailsService financialDetailsService;

	@BeforeEach
	void answerAsForAnAllowedCaller() {
		LoanApplicationResponse application = new LoanApplicationResponse(1L, "Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, LoanStatus.DRAFT, OffsetDateTime.parse("2026-12-22T00:00:00Z"));
		given(this.service.listLoanApplications(any())).willReturn(List.of(application));
		given(this.service.create(any())).willReturn(application);
		given(this.service.get(anyLong())).willReturn(application);
		given(this.service.update(anyLong(), any())).willReturn(application);
		given(this.service.availableActions(anyLong())).willReturn(List.of());
		given(this.service.perform(anyLong(), any())).willReturn(new ActionResult(application, false));
		given(this.service.history(anyLong())).willReturn(List.of());
		var details = FinancialDetailsExamples.details(FinancialDetailsExamples.W1_ANSWER);
		given(this.financialDetailsService.get(anyLong())).willReturn(details);
		given(this.financialDetailsService.replace(anyLong(), any()))
			.willReturn(new FinancialDetailsResult(details, false));
	}

	@Test
	@DisplayName("LP-4 P-1 Every endpoint lets a request through exactly when it is public or a role allows it; else 401 or 403")
	void everyEndpointAgainstEveryRoleSet() throws Exception {
		List<String> failures = new ArrayList<>();
		for (Caller caller : callers()) {
			for (Endpoint endpoint : ACCESS) {
				MockHttpServletRequestBuilder request = endpoint.request().build();
				if (caller.roles() != null) {
					request.with(EndpointAccessTest.roles(caller.roles().toArray(UserRole[]::new)));
				}
				MockHttpServletResponse response = this.mvc.perform(request).andReturn().getResponse();

				boolean allowed = endpoint.allowed() == null
						|| (caller.roles() != null && caller.roles().stream().anyMatch(endpoint.allowed()::contains));
				int expected = allowed ? endpoint.status() : (caller.roles() == null ? 401 : 403);
				String contentType = String.valueOf(response.getContentType());
				boolean problem = contentType.startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
				if (response.getStatus() != expected || (!allowed && !problem)) {
					failures.add(endpoint.name() + " with " + caller + ": expected " + expected
							+ (allowed ? "" : " problem detail") + ", got " + response.getStatus() + " "
							+ contentType);
				}
			}
		}
		assertThat(failures)
			.as("%d of %d cases fail; the shortest: %s", failures.size(), callers().size() * ACCESS.size(),
					failures.isEmpty() ? "none" : failures.get(0))
			.isEmpty();
	}

	/** No token, then all 16 role sets, the fewest roles first. */
	private static List<Caller> callers() {
		List<Caller> callers = new ArrayList<>();
		UserRole[] all = UserRole.values();
		for (int mask = 0; mask < (1 << all.length); mask++) {
			Set<UserRole> roles = EnumSet.noneOf(UserRole.class);
			for (int i = 0; i < all.length; i++) {
				if ((mask & (1 << i)) != 0) {
					roles.add(all[i]);
				}
			}
			callers.add(new Caller(roles));
		}
		callers.sort(Comparator.comparingInt(caller -> caller.roles().size()));
		callers.add(0, new Caller(null));
		return callers;
	}

	/** A caller: {@code roles} null for no token at all. */
	private record Caller(Set<UserRole> roles) {

		@Override
		public String toString() {
			return (this.roles == null) ? "no token" : "a token with roles " + this.roles;
		}

	}

	@FunctionalInterface
	private interface RequestFactory {

		MockHttpServletRequestBuilder build();

	}

	/** An endpoint from the "Access" table: {@code allowed} null for a public one. */
	private record Endpoint(String name, RequestFactory request, int status, Set<UserRole> allowed) {
	}

}
