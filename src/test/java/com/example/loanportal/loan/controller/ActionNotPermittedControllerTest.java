package com.example.loanportal.loan.controller;

import com.example.loanportal.SecurityConfiguration;
import com.example.loanportal.TestSecurityConfiguration;
import com.example.loanportal.api.model.ActionRequest;
import com.example.loanportal.api.model.LoanAction;
import com.example.loanportal.loan.exception.ActionNotPermittedException;
import com.example.loanportal.loan.service.LoanApplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LP-4 TC-8.3 (AC-8, D-6): the service's refusal of an action the caller's roles don't cover, over HTTP, as a 403
 * problem detail. The caller is a lending officer, so the filter chain lets the POST through to the controller (the
 * "Access" table); the service, mocked, refuses as in TC-8.1.
 */
@WebMvcTest(LoanApplicationActionsController.class)
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class })
@WithMockUser(roles = "LENDING_OFFICER")
class ActionNotPermittedControllerTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@Test
	@DisplayName("LP-4 TC-8.3 A lending officer's APPROVE the service refuses is a 403 problem detail naming APPROVE")
	void refusedActionIsForbidden() throws Exception {
		given(this.service.perform(eq(1L), any()))
			.willThrow(new ActionNotPermittedException(com.example.loanportal.loan.entity.LoanAction.APPROVE));

		this.mvc.perform(post("/api/loanApplications/1/actions").contentType(MediaType.APPLICATION_JSON).content("""
				{"action": "APPROVE"}
				"""))
			.andExpect(status().isForbidden())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(403))
			.andExpect(jsonPath("$.detail").value(containsString("APPROVE")))
			.andExpect(jsonPath("$.action").value("APPROVE"));
		then(this.service).should().perform(1L, new ActionRequest(LoanAction.APPROVE));
	}

}
