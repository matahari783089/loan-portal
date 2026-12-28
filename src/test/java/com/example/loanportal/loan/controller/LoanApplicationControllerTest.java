package com.example.loanportal.loan.controller;

import com.example.loanportal.SecurityConfiguration;
import com.example.loanportal.TestSecurityConfiguration;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.service.LoanApplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(LoanApplicationController.class)
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class })
// LP-4: a lending officer may call every endpoint here (Access table); who else may is EndpointAccessTest's.
@WithMockUser(roles = "LENDING_OFFICER")
class LoanApplicationControllerTest {

	private static final String VALID_BODY = """
			{"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
			""";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@Test
	@DisplayName("LP-2 TC-1.1 Creating an application answers 201 with a Draft and its Location")
	void postCreatesApplicationAndReturnsLocation() throws Exception {
		given(this.service.create(any())).willReturn(response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.DRAFT));

		this.mvc.perform(post("/api/loanApplications").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", "/api/loanApplications/42"))
			.andExpect(jsonPath("$.id").value(42))
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.createdAt").value("2026-11-19T10:00:00Z"));
	}

	@Test
	void postWithInvalidBodyReturnsProblemDetail() throws Exception {
		String invalid = """
				{"applicantName": "", "email": "not-an-email", "amount": 10, "termMonths": 1}
				""";

		this.mvc.perform(post("/api/loanApplications").contentType(MediaType.APPLICATION_JSON).content(invalid))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		then(this.service).shouldHaveNoInteractions();
	}

	/**
	 * Each body breaks exactly one rule from api.yml, so a rule that stops being enforced fails its own case.
	 */
	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', textBlock = """
			applicantName missing   | {"email": "ada@example.com", "amount": 25000, "termMonths": 48}
			applicantName empty     | {"applicantName": "", "email": "ada@example.com", "amount": 25000, "termMonths": 48}
			email missing           | {"applicantName": "Ada King", "amount": 25000, "termMonths": 48}
			email malformed         | {"applicantName": "Ada King", "email": "not-an-email", "amount": 25000, "termMonths": 48}
			amount missing          | {"applicantName": "Ada King", "email": "ada@example.com", "termMonths": 48}
			amount negative         | {"applicantName": "Ada King", "email": "ada@example.com", "amount": -1, "termMonths": 48}
			amount below minimum    | {"applicantName": "Ada King", "email": "ada@example.com", "amount": 999.99, "termMonths": 48}
			amount above maximum    | {"applicantName": "Ada King", "email": "ada@example.com", "amount": 500000.01, "termMonths": 48}
			termMonths missing      | {"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000}
			termMonths zero         | {"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000, "termMonths": 0}
			termMonths below minimum| {"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000, "termMonths": 5}
			termMonths above maximum| {"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000, "termMonths": 361}
			""")
	void invalidRequestReturnsBadRequest(String rule, String body) throws Exception {
		this.mvc.perform(post("/api/loanApplications").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400));

		this.mvc.perform(put("/api/loanApplications/42").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));

		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	void getReturnsApplication() throws Exception {
		given(this.service.get(42L)).willReturn(response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.SUBMITTED));

		this.mvc.perform(get("/api/loanApplications/42"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.applicantName").value("Ada King"))
			.andExpect(jsonPath("$.amount").value(25000.00));
	}

	@Test
	void getUnknownIdReturnsNotFound() throws Exception {
		given(this.service.get(7L)).willThrow(new LoanApplicationNotFoundException(7L));

		this.mvc.perform(get("/api/loanApplications/7"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value("No loan application with id 7"));
	}

	@Test
	@DisplayName("LP-2 TC-2.1 Changing a Draft answers 200 with the new details")
	void putUpdatesApplication() throws Exception {
		given(this.service.update(eq(42L), any()))
			.willReturn(response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.DRAFT));

		this.mvc.perform(put("/api/loanApplications/42").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.applicantName").value("Ada King"))
			.andExpect(jsonPath("$.amount").value(25000.00))
			.andExpect(jsonPath("$.status").value("DRAFT"));
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource({ "LP-2 TC-3.1, SUBMITTED", "LP-2 TC-3.2, DECLINED" })
	@DisplayName("LP-2 TC-3.1, TC-3.2 Changing an application that is no longer a Draft is a 409 naming its status")
	void putOnApplicationThatIsNoLongerADraftReturnsConflict(String testCase, LoanStatus status) throws Exception {
		given(this.service.update(eq(42L), any())).willThrow(new LoanApplicationNotEditableException(42L, status));

		this.mvc.perform(put("/api/loanApplications/42").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isConflict())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(containsString(status.name())));
	}

	@Test
	@DisplayName("LP-2 TC-4.1 Creating a Draft without email is a 400 naming email")
	void postWithoutEmailNamesEmail() throws Exception {
		this.mvc.perform(post("/api/loanApplications").contentType(MediaType.APPLICATION_JSON).content("""
				{"applicantName": "Ada King", "amount": 25000.00, "termMonths": 48}
				"""))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(containsString("email")));
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-2 TC-31.2 An Expired application can still be read by its ID")
	void getReturnsAnExpiredApplication() throws Exception {
		given(this.service.get(42L))
			.willReturn(response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.EXPIRED));

		this.mvc.perform(get("/api/loanApplications/42"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("EXPIRED"));
	}

	@Test
	void listReturnsAllApplications() throws Exception {
		given(this.service.listLoanApplications(null)).willReturn(List.of(
				response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.SUBMITTED),
				response(43L, "Grace Hopper", com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED)));

		this.mvc.perform(get("/api/loanApplications"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].id").value(42))
			.andExpect(jsonPath("$[1].applicantName").value("Grace Hopper"))
			.andExpect(jsonPath("$[1].status").value("CREDIT_APPROVED"));
	}

	@Test
	void listReturnsEmptyArrayWhenThereAreNoApplications() throws Exception {
		given(this.service.listLoanApplications(null)).willReturn(List.of());

		this.mvc.perform(get("/api/loanApplications"))
			.andExpect(status().isOk())
			.andExpect(content().json("[]"));
	}

	@Test
	@DisplayName("LP-2 TC-34.4 The list with status=SUBMITTED asks the service for Submitted and answers 200 with its list")
	void listWithStatusPassesItToTheService() throws Exception {
		given(this.service.listLoanApplications(com.example.loanportal.api.model.LoanStatus.SUBMITTED))
			.willReturn(List.of(response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.SUBMITTED)));

		this.mvc.perform(get("/api/loanApplications").param("status", "SUBMITTED"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].id").value(42))
			.andExpect(jsonPath("$[0].status").value("SUBMITTED"));
		then(this.service).should().listLoanApplications(com.example.loanportal.api.model.LoanStatus.SUBMITTED);
	}

	@ParameterizedTest(name = "{0} status={1} is a 400 naming status")
	@CsvSource({ "LP-2 TC-35.1, APPROVED", "LP-2 TC-35.2, submitted" })
	@DisplayName("LP-2 TC-35.1, TC-35.2 The list with a status that isn't one of the statuses is a 400 naming status")
	void listWithUnknownStatusIsABadRequest(String testCase, String value) throws Exception {
		this.mvc.perform(get("/api/loanApplications").param("status", value))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(containsString("status")));
		then(this.service).shouldHaveNoInteractions();
	}

	private static LoanApplicationResponse response(long id, String name, com.example.loanportal.api.model.LoanStatus status) {
		return new LoanApplicationResponse(id, name, "ada@example.com", new BigDecimal("25000.00"), 48, status,
				OffsetDateTime.parse("2026-11-19T10:00:00Z"));
	}

}
