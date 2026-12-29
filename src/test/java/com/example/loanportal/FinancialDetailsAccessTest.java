package com.example.loanportal;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import com.example.loanportal.loan.service.FinancialDetailsResult;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.repayment.service.RepaymentCalculator;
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

import static com.example.loanportal.UserRole.LENDING_OFFICER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/** The "Access" table of LP-20's acceptance criteria, against no token and every set of the four roles (AC-18). */
@WebMvcTest
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class, RepaymentCalculator.class })
class FinancialDetailsAccessTest {

	private static final String PATH = "/api/loanApplications/1/financialDetails";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private FinancialDetailsService service;

	@MockitoBean
	private LoanApplicationService loanApplicationService;

	@Test
	@DisplayName("LP-20 TC-18.1 Any role may read financial details, only a lending officer record them; else 401 or 403")
	void everyRoleSetAgainstBothEndpoints() throws Exception {
		given(this.service.get(anyLong()))
			.willReturn(FinancialDetailsExamples.details(FinancialDetailsExamples.W1_ANSWER));
		given(this.service.replace(anyLong(), any())).willReturn(new FinancialDetailsResult(
				FinancialDetailsExamples.details(FinancialDetailsExamples.W1_ANSWER), false));

		List<String> failures = new ArrayList<>();
		check(null, failures);
		for (int mask = 0; mask < (1 << UserRole.values().length); mask++) {
			Set<UserRole> roles = EnumSet.noneOf(UserRole.class);
			for (UserRole role : UserRole.values()) {
				if ((mask & (1 << role.ordinal())) != 0) {
					roles.add(role);
				}
			}
			check(roles, failures);
		}

		assertThat(failures).isEmpty();
	}

	private void check(Set<UserRole> roles, List<String> failures) throws Exception {
		boolean mayRead = roles != null && !roles.isEmpty();
		boolean mayRecord = roles != null && roles.contains(LENDING_OFFICER);
		check("GET", get(PATH), roles, mayRead, failures);
		check("PUT", put(PATH).contentType(MediaType.APPLICATION_JSON).content(FinancialDetailsExamples.W1_REQUEST),
				roles, mayRecord, failures);
	}

	/** @param roles null for no token at all */
	private void check(String name, MockHttpServletRequestBuilder request, Set<UserRole> roles, boolean allowed,
			List<String> failures) throws Exception {
		if (roles != null) {
			request.with(EndpointAccessTest.roles(roles.toArray(UserRole[]::new)));
		}
		MockHttpServletResponse response = this.mvc.perform(request).andReturn().getResponse();
		int expected = allowed ? 200 : (roles == null) ? 401 : 403;
		boolean problem = String.valueOf(response.getContentType())
			.startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		if (response.getStatus() != expected || problem == allowed) {
			failures.add(name + " with " + ((roles != null) ? "roles " + roles : "no token") + ": expected " + expected
					+ ", got " + response.getStatus() + " " + response.getContentType());
		}
	}

}
