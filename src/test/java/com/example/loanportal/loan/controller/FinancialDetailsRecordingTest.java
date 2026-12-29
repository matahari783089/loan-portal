package com.example.loanportal.loan.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.example.loanportal.FinancialDetailsExamples;
import com.example.loanportal.SecurityConfiguration;
import com.example.loanportal.TestSecurityConfiguration;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.mapper.FinancialDetailsMapperImpl;
import com.example.loanportal.loan.repository.FinancialDetailsRepository;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import com.example.loanportal.loan.service.FinancialDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * What a recording writes as JSON text and to the log, with the real service and mapper behind the endpoint and only
 * the repositories mocked.
 */
@WebMvcTest(FinancialDetailsController.class)
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class, FinancialDetailsService.class,
		FinancialDetailsMapperImpl.class })
@WithMockUser(roles = "LENDING_OFFICER")
@ExtendWith(OutputCaptureExtension.class)
class FinancialDetailsRecordingTest {

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private LoanApplicationRepository applications;

	@MockitoBean
	private FinancialDetailsRepository repository;

	@BeforeEach
	void aDraftWithoutDetails() {
		given(this.applications.findById(1L)).willReturn(Optional.of(new LoanApplication("Ada King",
				"ada@example.com", new BigDecimal("15000.00"), 36, LoanStatus.DRAFT, Instant.EPOCH)));
		given(this.repository.findByLoanApplicationId(1L)).willReturn(Optional.empty());
		given(this.repository.save(any())).willAnswer(call -> call.getArgument(0));
	}

	@Test
	@DisplayName("LP-20 TC-15.1 W-1 The JSON text has every amount with 2 decimal places: 3500.00 and 450.50")
	void amountsAreWrittenWithTwoDecimalPlaces() throws Exception {
		String json = record(FinancialDetailsExamples.W1_REQUEST).andExpect(status().isCreated())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andReturn()
			.getResponse()
			.getContentAsString();

		assertThat(json).contains("\"amount\":3500.00,", "\"amount\":450.50,", "\"amount\":280.50,",
				"\"balance\":12000.00,", "\"repayment\":410.35,", "\"limit\":5000.00}", "\"value\":18250.75}");
	}

	@Test
	@DisplayName("LP-20 TC-19.1 The log has the application's ID and none of the values, recorded or refused")
	void nothingDeclaredIsLogged(CapturedOutput output) throws Exception {
		record(FinancialDetailsExamples.W1_REQUEST).andExpect(status().isCreated());
		record(FinancialDetailsExamples.with("loans[0].repayment", "410.355")).andExpect(status().isBadRequest());

		// Without each line's time, level and process ID, whose digits could match an amount by chance.
		String messages = output.getAll().replaceAll("(?m)^\\S+ +[A-Z]+ \\d+ ---", "");
		assertThat(messages).contains("inancial details of loan application 1 recorded");
		for (String value : List.of("3500", "450.5", "280.5", "12000", "410.35", "5000", "18250.75", "SALARY", "RENTAL",
				"GROCERIES", "CAR_LOAN", "SAVINGS", "FORTNIGHTLY", "WEEKLY", "MONTHLY", "NSW", "FULL_TIME")) {
			assertThat(messages).doesNotContain(value);
		}
	}

	private ResultActions record(String body) throws Exception {
		return this.mvc
			.perform(put("/api/loanApplications/1/financialDetails").contentType(MediaType.APPLICATION_JSON).content(body));
	}

}
