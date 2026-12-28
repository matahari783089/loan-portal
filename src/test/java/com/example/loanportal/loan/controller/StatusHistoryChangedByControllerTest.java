package com.example.loanportal.loan.controller;

import java.time.OffsetDateTime;
import java.util.List;

import com.example.loanportal.SecurityConfiguration;
import com.example.loanportal.TestSecurityConfiguration;
import com.example.loanportal.api.model.ActorRole;
import com.example.loanportal.api.model.LoanStatus;
import com.example.loanportal.api.model.StatusChange;
import com.example.loanportal.api.model.StatusChangeAction;
import com.example.loanportal.loan.service.LoanApplicationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LP-4 TC-17.2 and TC-17.3 (AC-17, D-13) over HTTP: the history's {@code changedBy} is returned where a username was
 * recorded and left out of the JSON where none was, with the service mocked. Reading {@code changed_by} from the
 * database is {@code StatusChangeAuditRepositoryTest}'s.
 */
@WebMvcTest(LoanApplicationActionsController.class)
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class })
@WithMockUser(roles = "ASSESSOR")
class StatusHistoryChangedByControllerTest {

	private static final String HISTORY = "/api/loanApplications/42/history";

	private static final OffsetDateTime CHANGED_AT = OffsetDateTime.parse("2026-12-15T09:00:00Z");

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationService service;

	@Test
	@DisplayName("LP-4 TC-17.2 A row from before V3, read as an assessor, is returned without changedBy")
	void rowFromBeforeV3HasNoChangedBy() throws Exception {
		given(this.service.history(42L))
			.willReturn(List.of(new StatusChange(LoanStatus.SUBMITTED, StatusChangeAction.MIGRATED, ActorRole.APPLICANT,
					CHANGED_AT)));

		this.mvc.perform(get(HISTORY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].action").value("MIGRATED"))
			.andExpect(jsonPath("$[0].toStatus").value("SUBMITTED"))
			.andExpect(jsonPath("$[0].changedBy").doesNotExist());
	}

	@Test
	@DisplayName("LP-4 TC-17.3 changedBy is officer on the officer's row and left out on the expiry job's")
	void eachRowHasItsUsername() throws Exception {
		given(this.service.history(42L)).willReturn(List.of(
				new StatusChange(LoanStatus.EXPIRED, StatusChangeAction.EXPIRE, ActorRole.SYSTEM, CHANGED_AT)
					.fromStatus(LoanStatus.DRAFT),
				new StatusChange(LoanStatus.DRAFT, StatusChangeAction.CREATE, ActorRole.APPLICANT, CHANGED_AT)
					.changedBy("officer")));

		this.mvc.perform(get(HISTORY))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.length()").value(2))
			.andExpect(jsonPath("$[0].action").value("EXPIRE"))
			.andExpect(jsonPath("$[0].changedBy").doesNotExist())
			.andExpect(jsonPath("$[1].action").value("CREATE"))
			.andExpect(jsonPath("$[1].changedBy").value("officer"));
	}

}
