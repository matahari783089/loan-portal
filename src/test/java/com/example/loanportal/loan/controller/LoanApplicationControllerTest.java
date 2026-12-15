package com.example.loanportal.loan.controller;

import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.service.LoanApplicationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(LoanApplicationController.class)
class LoanApplicationControllerTest {

	private static final String VALID_BODY = """
			{"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
			""";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@Test
	void postCreatesApplicationAndReturnsLocation() throws Exception {
		given(this.service.submit(any())).willReturn(response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.SUBMITTED));

		this.mvc.perform(post("/api/loanApplications").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", "/api/loanApplications/42"))
			.andExpect(jsonPath("$.id").value(42))
			.andExpect(jsonPath("$.status").value("SUBMITTED"))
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
	void putUpdatesApplication() throws Exception {
		given(this.service.update(eq(42L), any())).willReturn(response(42L, "Ada King", com.example.loanportal.api.model.LoanStatus.SUBMITTED));

		this.mvc.perform(put("/api/loanApplications/42").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.applicantName").value("Ada King"));
	}

	@Test
	void putOnApprovedApplicationReturnsConflict() throws Exception {
		given(this.service.update(eq(42L), any()))
			.willThrow(new LoanApplicationNotEditableException(42L, LoanStatus.CREDIT_APPROVED));

		this.mvc.perform(put("/api/loanApplications/42").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
			.andExpect(status().isConflict())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

	@Test
	void listReturnsAllApplications() throws Exception {
		given(this.service.listLoanApplications()).willReturn(List.of(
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
		given(this.service.listLoanApplications()).willReturn(List.of());

		this.mvc.perform(get("/api/loanApplications"))
			.andExpect(status().isOk())
			.andExpect(content().json("[]"));
	}

	private static LoanApplicationResponse response(long id, String name, com.example.loanportal.api.model.LoanStatus status) {
		return new LoanApplicationResponse(id, name, "ada@example.com", new BigDecimal("25000.00"), 48, status,
				OffsetDateTime.parse("2026-11-19T10:00:00Z"));
	}

}
