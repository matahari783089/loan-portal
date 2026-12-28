package com.example.loanportal.loan.controller;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.loanportal.SecurityConfiguration;
import com.example.loanportal.TestSecurityConfiguration;
import com.example.loanportal.api.model.ActionOption;
import com.example.loanportal.api.model.ActionRequest;
import com.example.loanportal.api.model.ActorRole;
import com.example.loanportal.api.model.LoanAction;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.api.model.LoanStatus;
import com.example.loanportal.api.model.ReasonCode;
import com.example.loanportal.api.model.StatusChange;
import com.example.loanportal.api.model.StatusChangeAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.exception.ActionNotAllowedException;
import com.example.loanportal.loan.exception.InvalidActionInputException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.service.ActionResult;
import com.example.loanportal.loan.service.LoanApplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The actions endpoints over HTTP, with the service mocked: status codes, {@code Location}, problem details, and the
 * 400s raised before the service runs (LP-2 D-9, D-10). The workflow's own rules are tested in
 * {@code LoanWorkflowTest}.
 */
@WebMvcTest(LoanApplicationActionsController.class)
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class })
// LP-4: a lending officer may call every endpoint here (Access table); who else may is EndpointAccessTest's.
@WithMockUser(roles = "LENDING_OFFICER")
class LoanApplicationActionsControllerTest {

	private static final String ACTIONS = "/api/loanApplications/42/actions";

	private static final String HISTORY = "/api/loanApplications/42/history";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@Test
	@DisplayName("LP-2 TC-5.1 An action that changes the status answers 200 with the application")
	void performsAnAction() throws Exception {
		given(this.service.perform(eq(42L), any()))
			.willReturn(new ActionResult(response(42L, LoanStatus.SUBMITTED), false));

		this.mvc.perform(post(ACTIONS).contentType(MediaType.APPLICATION_JSON).content("""
				{"action": "SUBMIT"}
				"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("SUBMITTED"));
		then(this.service).should().perform(42L, new ActionRequest(LoanAction.SUBMIT));
	}

	@Test
	@DisplayName("LP-2 TC-17.1 REINSTATE answers 201 with the new Draft and its Location")
	void reinstateAnswersCreated() throws Exception {
		LoanApplicationResponse draft = response(43L, LoanStatus.DRAFT).reinstatedFromId(42L);
		given(this.service.perform(eq(42L), any())).willReturn(new ActionResult(draft, true));

		this.mvc.perform(post(ACTIONS).contentType(MediaType.APPLICATION_JSON).content("""
				{"action": "REINSTATE"}
				"""))
			.andExpect(status().isCreated())
			.andExpect(header().string("Location", "/api/loanApplications/43"))
			.andExpect(jsonPath("$.status").value("DRAFT"))
			.andExpect(jsonPath("$.reinstatedFromId").value(42));
	}

	@Test
	@DisplayName("LP-2 TC-18.1 An action the status doesn't allow is a 409 naming it, the status and what's available")
	void actionNotAllowedIsConflict() throws Exception {
		given(this.service.perform(eq(42L), any())).willThrow(new ActionNotAllowedException(
				com.example.loanportal.loan.entity.LoanAction.APPROVE,
				com.example.loanportal.loan.entity.LoanStatus.DRAFT,
				List.of(com.example.loanportal.loan.entity.LoanAction.SUBMIT,
						com.example.loanportal.loan.entity.LoanAction.WITHDRAW)));

		this.mvc.perform(post(ACTIONS).contentType(MediaType.APPLICATION_JSON).content("""
				{"action": "APPROVE"}
				"""))
			.andExpect(status().isConflict())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(allOf(containsString("APPROVE"), containsString("DRAFT"),
					containsString("SUBMIT, WITHDRAW"))))
			// INC-35: status is the HTTP status; the application's status has its own name.
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.currentStatus").value("DRAFT"))
			.andExpect(jsonPath("$.availableActions[1]").value("WITHDRAW"));
	}

	@Test
	@DisplayName("LP-2 TC-21.1 An action that loses to a concurrent change is a 409 asking the client to reload")
	void concurrentChangeIsConflict() throws Exception {
		given(this.service.perform(eq(42L), any()))
			.willThrow(new ObjectOptimisticLockingFailureException(LoanApplication.class, 42L));

		this.mvc.perform(post(ACTIONS).contentType(MediaType.APPLICATION_JSON).content("""
				{"action": "DECLINE", "reasonCode": "AFFORDABILITY"}
				"""))
			.andExpect(status().isConflict())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail")
				.value("The application was changed by another action; reload it and try again."));
	}

	@Test
	@DisplayName("LP-2 TC-23.1 A rule the workflow checks is a 400 problem detail naming the field")
	void workflowInputRuleIsBadRequest() throws Exception {
		given(this.service.perform(eq(42L), any()))
			.willThrow(new InvalidActionInputException("reasonCode", "is required for DECLINE"));

		this.mvc.perform(post(ACTIONS).contentType(MediaType.APPLICATION_JSON).content("""
				{"action": "DECLINE"}
				"""))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(containsString("reasonCode")));
	}

	@Test
	@DisplayName("LP-2 TC-23.4 Reason text over 500 characters is a 400 naming reasonText and the limit, before the service")
	void longReasonTextIsBadRequest() throws Exception {
		String body = "{\"action\": \"DECLINE\", \"reasonCode\": \"OTHER\", \"reasonText\": \"" + "x".repeat(501)
				+ "\"}";

		this.mvc.perform(post(ACTIONS).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(allOf(containsString("reasonText"), containsString("500"))));
		then(this.service).shouldHaveNoInteractions();
	}

	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = { "PUBLISH", "EXPIRE" })
	@DisplayName("LP-2 TC-23.6, TC-29.1 An action that doesn't exist, or EXPIRE, is a 400 naming action, before the service")
	void unknownActionIsBadRequest(String action) throws Exception {
		String body = "{\"action\": \"" + action + "\"}";

		this.mvc.perform(post(ACTIONS).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(containsString("action")));
		then(this.service).shouldHaveNoInteractions();
	}

	@Test
	@DisplayName("LP-2 TC-22.1 The available actions are listed with their role, codes and conditions")
	void listsActions() throws Exception {
		given(this.service.availableActions(42L)).willReturn(List.of(
				new ActionOption(LoanAction.SUBMIT, ActorRole.APPLICANT, true, List.of(), false, List.of()),
				new ActionOption(LoanAction.WITHDRAW, ActorRole.APPLICANT, true,
						List.of(ReasonCode.NO_LONGER_NEEDED, ReasonCode.OTHER), false, List.of())));

		this.mvc.perform(get(ACTIONS))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].action").value("SUBMIT"))
			.andExpect(jsonPath("$[0].role").value("APPLICANT"))
			.andExpect(jsonPath("$[0].available").value(true))
			.andExpect(jsonPath("$[1].action").value("WITHDRAW"))
			.andExpect(jsonPath("$[1].reasonCodes[0]").value("NO_LONGER_NEEDED"))
			.andExpect(jsonPath("$[1].reasonRequired").value(false))
			.andExpect(jsonPath("$[1].conditions").isEmpty());
	}

	// ---- Status history (AC-32, AC-33) ----

	@Test
	@DisplayName("LP-2 TC-32.1 W-2's history is returned newest first, each change with its time in UTC")
	void historyIsNewestFirst() throws Exception {
		given(this.service.history(42L)).willReturn(List.of(
				change(LoanStatus.IN_ASSESSMENT, LoanStatus.DECLINED, StatusChangeAction.DECLINE, ActorRole.ASSESSOR)
					.reasonCode(ReasonCode.AFFORDABILITY)
					.reasonText("Expenses exceed income"),
				change(LoanStatus.SUBMITTED, LoanStatus.IN_ASSESSMENT, StatusChangeAction.START_ASSESSMENT,
						ActorRole.ASSESSOR),
				change(LoanStatus.DRAFT, LoanStatus.SUBMITTED, StatusChangeAction.SUBMIT, ActorRole.APPLICANT),
				change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE, ActorRole.APPLICANT)));

		this.mvc.perform(get(HISTORY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(4))
			.andExpect(jsonPath("$[*].action").value(org.hamcrest.Matchers.contains("DECLINE", "START_ASSESSMENT",
					"SUBMIT", "CREATE")))
			.andExpect(jsonPath("$[0].fromStatus").value("IN_ASSESSMENT"))
			.andExpect(jsonPath("$[0].toStatus").value("DECLINED"))
			.andExpect(jsonPath("$[0].role").value("ASSESSOR"))
			.andExpect(jsonPath("$[0].reasonCode").value("AFFORDABILITY"))
			.andExpect(jsonPath("$[0].reasonText").value("Expenses exceed income"))
			.andExpect(jsonPath("$[0].changedAt").value("2026-12-15T09:00:00Z"))
			.andExpect(jsonPath("$[3].fromStatus").doesNotExist())
			.andExpect(jsonPath("$[3].toStatus").value("DRAFT"));
	}

	@Test
	@DisplayName("LP-2 TC-32.2 The signature's date and document reference are returned on its entry only")
	void historyShowsSignatureEvidence() throws Exception {
		given(this.service.history(42L)).willReturn(List.of(
				change(LoanStatus.CONTRACT_SIGNED, LoanStatus.SETTLED, StatusChangeAction.RECORD_SETTLEMENT,
						ActorRole.SYSTEM),
				change(LoanStatus.CONTRACT_SENT, LoanStatus.CONTRACT_SIGNED, StatusChangeAction.RECORD_SIGNATURE,
						ActorRole.APPLICANT)
					.signedOn(java.time.LocalDate.parse("2026-12-12"))
					.documentReference("CT-1001")));

		this.mvc.perform(get(HISTORY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$[1].signedOn").value("2026-12-12"))
			.andExpect(jsonPath("$[1].documentReference").value("CT-1001"))
			.andExpect(jsonPath("$[0].signedOn").doesNotExist())
			.andExpect(jsonPath("$[0].documentReference").doesNotExist());
	}

	@Test
	@DisplayName("LP-2 TC-32.3 An expired application's history is returned, the expiry first, by the System role")
	void historyOfAnExpiredApplication() throws Exception {
		given(this.service.history(42L)).willReturn(List.of(
				change(LoanStatus.DRAFT, LoanStatus.EXPIRED, StatusChangeAction.EXPIRE, ActorRole.SYSTEM),
				change(null, LoanStatus.DRAFT, StatusChangeAction.CREATE, ActorRole.APPLICANT)));

		this.mvc.perform(get(HISTORY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].action").value("EXPIRE"))
			.andExpect(jsonPath("$[0].toStatus").value("EXPIRED"))
			.andExpect(jsonPath("$[0].role").value("SYSTEM"));
	}

	@Test
	@DisplayName("LP-2 TC-33.1 The history of an unknown application is a 404 problem detail")
	void historyOfUnknownApplicationIsNotFound() throws Exception {
		given(this.service.history(999L)).willThrow(new LoanApplicationNotFoundException(999L));

		this.mvc.perform(get("/api/loanApplications/999/history"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

	private static StatusChange change(LoanStatus from, LoanStatus to, StatusChangeAction action, ActorRole role) {
		return new StatusChange(to, action, role, OffsetDateTime.parse("2026-12-15T09:00:00Z")).fromStatus(from);
	}

	@Test
	@DisplayName("LP-2 TC-26.1 An unknown application is a 404 for an action and for the list of actions")
	void unknownApplicationIsNotFound() throws Exception {
		given(this.service.perform(eq(999L), any())).willThrow(new LoanApplicationNotFoundException(999L));
		given(this.service.availableActions(999L)).willThrow(new LoanApplicationNotFoundException(999L));

		this.mvc.perform(post("/api/loanApplications/999/actions").contentType(MediaType.APPLICATION_JSON).content("""
				{"action": "SUBMIT"}
				"""))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
		this.mvc.perform(get("/api/loanApplications/999/actions"))
			.andExpect(status().isNotFound())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

	private static LoanApplicationResponse response(long id, LoanStatus status) {
		return new LoanApplicationResponse(id, "Ada King", "ada@example.com", new BigDecimal("25000.00"), 48, status,
				OffsetDateTime.parse("2026-12-15T09:00:00Z"));
	}

}
