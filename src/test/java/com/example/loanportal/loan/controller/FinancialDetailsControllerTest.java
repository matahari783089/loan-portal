package com.example.loanportal.loan.controller;

import java.time.Duration;
import java.util.List;
import java.util.stream.Stream;

import com.example.loanportal.FinancialDetailsExamples;
import com.example.loanportal.JacksonConfiguration;
import com.example.loanportal.SecurityConfiguration;
import com.example.loanportal.TestSecurityConfiguration;
import com.example.loanportal.api.model.FinancialDetails;
import com.example.loanportal.api.model.Income;
import com.example.loanportal.api.model.IncomeType;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.exception.FinancialDetailsNotFoundException;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.service.FinancialDetailsResult;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * LP-20 test cases for recording and reading financial details over HTTP, with the services mocked: status codes, the
 * contract's rules and the text of each error. Who may call the endpoints is {@code FinancialDetailsAccessTest}'s.
 */
@WebMvcTest
@Import({ SecurityConfiguration.class, JacksonConfiguration.class, TestSecurityConfiguration.class,
		RepaymentCalculator.class })
@WithMockUser(roles = "LENDING_OFFICER")
class FinancialDetailsControllerTest {

	private static final String PATH = "/api/loanApplications/1/financialDetails";

	private static final List<String> LISTS = FinancialDetailsExamples.LISTS;

	private static final List<String> ENUMS = FinancialDetailsExamples.ENUMS;

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private FinancialDetailsService service;

	@MockitoBean
	private LoanApplicationService loanApplicationService;

	// ---- Recording (AC-1 to AC-4) ----

	@Test
	@DisplayName("LP-20 TC-1.1 W-1 Recording details for a Draft without any answers 201 with them")
	void recordingForTheFirstTime() throws Exception {
		given(this.service.replace(eq(1L), any())).willReturn(result(FinancialDetailsExamples.W1_ANSWER, true));

		record(FinancialDetailsExamples.W1_REQUEST).andExpect(status().isCreated())
			.andExpect(content().json(FinancialDetailsExamples.W1_ANSWER, JsonCompareMode.STRICT));

		ArgumentCaptor<FinancialDetails> sent = ArgumentCaptor.captor();
		then(this.service).should().replace(eq(1L), sent.capture());
		assertThat(sent.getValue().getIncomes()).extracting(Income::getType)
			.containsExactly(IncomeType.SALARY, IncomeType.RENTAL);
		assertThat(sent.getValue().getIncomes().get(0).getAmount()).isEqualByComparingTo("3500");
		assertThat(sent.getValue().getHousehold().getDependants()).isEqualTo(1);
		assertThat(sent.getValue().getCreditCards().get(0).getLimit()).isEqualByComparingTo("5000");
	}

	@Test
	@DisplayName("LP-20 TC-1.3 W-12 Nothing to declare is accepted, and every list is returned empty")
	void recordingEmptyLists() throws Exception {
		given(this.service.replace(eq(1L), any())).willReturn(result(FinancialDetailsExamples.W12, true));

		record(FinancialDetailsExamples.W12).andExpect(status().isCreated())
			.andExpect(content().json(FinancialDetailsExamples.W12, JsonCompareMode.STRICT));
	}

	@Test
	@DisplayName("LP-20 TC-2.1 W-2 Replacing a Draft's details answers 200 with the new ones")
	void replacing() throws Exception {
		given(this.service.replace(eq(1L), any())).willReturn(result(FinancialDetailsExamples.W2, false));

		record(FinancialDetailsExamples.W2).andExpect(status().isOk())
			.andExpect(content().json(FinancialDetailsExamples.W2, JsonCompareMode.STRICT));
	}

	@Test
	@DisplayName("LP-20 TC-3.1 W-3 Recording details for a Submitted application is a 409 naming its status")
	void recordingForASubmittedApplication() throws Exception {
		given(this.service.replace(eq(1L), any()))
			.willThrow(new LoanApplicationNotEditableException(1L, LoanStatus.SUBMITTED));

		expectProblem(record(FinancialDetailsExamples.W1_REQUEST), 409)
			.andExpect(jsonPath("$.detail").value("Loan application 1 is SUBMITTED and can no longer be changed"));
	}

	@Test
	@DisplayName("LP-20 TC-4.1 Recording details for an application that doesn't exist is a 404")
	void recordingForAnUnknownApplication() throws Exception {
		given(this.service.replace(eq(999L), any())).willThrow(new LoanApplicationNotFoundException(999L));

		expectProblem(this.mvc.perform(put("/api/loanApplications/999/financialDetails")
			.contentType(MediaType.APPLICATION_JSON)
			.content(FinancialDetailsExamples.W1_REQUEST)), 404)
			.andExpect(jsonPath("$.detail").value("No loan application with id 999"));
	}

	// ---- Validation (AC-8 to AC-13, AC-22) ----

	@ParameterizedTest(name = "LP-20 TC-8.1 W-7 Without {0} the request is a 400 naming it")
	@MethodSource("everyField")
	void aMissingFieldIsNamed(String field) throws Exception {
		expectRefused(FinancialDetailsExamples.without(field), field + " must not be null");
	}

	/** Every field of the "Inputs" table: the lists, the plain fields, and each field of a list's first entry. */
	private static Stream<String> everyField() {
		return Stream.of(LISTS, FinancialDetailsExamples.AMOUNTS, ENUMS,
				List.of("household", "household.adults", "household.dependants")).flatMap(List::stream);
	}

	@ParameterizedTest(name = "{0} {1} of {2} is a 400: {3}")
	@CsvSource(delimiter = '|', textBlock = """
			LP-20 TC-9.1 W-4 | incomes[0].amount    | 0            | incomes[0].amount must be at least 0.01
			LP-20 TC-9.1 W-5 | creditCards[0].limit | 100000000.01 | creditCards[0].limit must be at most 100000000
			LP-20 TC-9.1 W-6 | loans[0].repayment   | 410.355      | loans[0].repayment must be a multiple of 0.01
			""")
	void anInvalidAmountIsNamedWithItsRule(String id, String field, String amount, String problem) throws Exception {
		expectRefused(FinancialDetailsExamples.with(field, amount), problem)
			.andExpect(jsonPath("$.detail").value("Invalid request content: " + problem));
	}

	@Test
	@DisplayName("LP-20 TC-9.2 An amount with a huge exponent is a 400 within a second")
	void aHugeExponentIsRefusedQuickly() throws Exception {
		// The first request loads classes, which is not what this measures.
		record(FinancialDetailsExamples.with("incomes[0].amount", "0"));

		assertTimeout(Duration.ofSeconds(1),
				() -> expectRefused(FinancialDetailsExamples.with("incomes[0].amount", "1E999999999"),
						"incomes[0].amount must be at most 100000000"));
	}

	@ParameterizedTest(name = "{0} {1} of {2} is a 400: it {3}")
	@CsvSource(delimiter = '|', textBlock = """
			LP-20 TC-10.1 | household.adults     | 0  | must be at least 1
			LP-20 TC-10.1 | household.adults     | 11 | must be at most 10
			LP-20 TC-10.1 | household.dependants | -1 | must be at least 0
			LP-20 TC-10.1 | household.dependants | 21 | must be at most 20
			""")
	void aHouseholdOutsideItsLimitsIsRefused(String id, String field, String number, String rule) throws Exception {
		expectRefused(FinancialDetailsExamples.with(field, number), field + " " + rule);
	}

	@ParameterizedTest(name = "{0} {1} of {2} is accepted")
	@CsvSource(delimiter = '|', textBlock = """
			LP-20 TC-10.2 | household.adults     | 1
			LP-20 TC-10.2 | household.adults     | 10
			LP-20 TC-10.2 | household.dependants | 0
			LP-20 TC-10.2 | household.dependants | 20
			""")
	void aHouseholdAtItsLimitsIsAccepted(String id, String field, String number) throws Exception {
		expectAccepted(FinancialDetailsExamples.with(field, number));
	}

	@ParameterizedTest(name = "LP-20 TC-11.1 W-8 21 {0} are a 400 naming the list and its limit")
	@FieldSource("LISTS")
	void aListThatIsTooLongIsRefused(String list) throws Exception {
		expectRefused(FinancialDetailsExamples.withEntries(list, 21), list + " must have at most 20 entries");
	}

	@ParameterizedTest(name = "LP-20 TC-11.2 20 {0} are accepted")
	@FieldSource("LISTS")
	void aFullListIsAccepted(String list) throws Exception {
		expectAccepted(FinancialDetailsExamples.withEntries(list, 20));
	}

	@ParameterizedTest(name = "LP-20 TC-12.1 W-9 A value {0} doesn't allow is a 400 naming it")
	@FieldSource("ENUMS")
	void aValueOutsideTheListOfValuesIsRefused(String field) throws Exception {
		// The value is refused while the body is read, where the position in the list isn't known (D-10).
		expectRefused(FinancialDetailsExamples.with(field, "\"DAILY\""),
				field.replace("[0]", "") + " has a value that isn't allowed");
	}

	@ParameterizedTest(name = "LP-20 TC-13.1 W-10 A null entry in {0} is a 400 naming the list")
	@FieldSource("LISTS")
	void aNullEntryIsRefused(String list) throws Exception {
		expectRefused(FinancialDetailsExamples.with(list, "[null]"), list + " has a value that isn't allowed");
	}

	@ParameterizedTest(name = "{0} {1} of {2} is a 400, not cut to a whole number")
	@CsvSource(delimiter = '|', textBlock = """
			LP-20 TC-22.1 | household.adults     | 2.5
			LP-20 TC-22.1 | household.dependants | 1.5
			""")
	void aFractionInAWholeNumberIsRefused(String id, String field, String number) throws Exception {
		expectRefused(FinancialDetailsExamples.with(field, number), field + " has a value that isn't allowed");
	}

	@Test
	@DisplayName("LP-20 TC-22.2 Creating an application with a term of 48.5 months is a 400 naming termMonths")
	void aFractionalTermIsRefused() throws Exception {
		expectProblem(this.mvc.perform(post("/api/loanApplications").contentType(MediaType.APPLICATION_JSON).content("""
				{"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48.5}
				""")), 400)
			.andExpect(jsonPath("$.detail").value(containsString("termMonths has a value that isn't allowed")));

		then(this.loanApplicationService).shouldHaveNoInteractions();
	}

	// ---- Reading (AC-16, AC-17) ----

	@Test
	@DisplayName("LP-20 TC-16.1 W-11 Reading details when none are recorded is a 404 saying so")
	void readingWhenNoneAreRecorded() throws Exception {
		given(this.service.get(2L)).willThrow(new FinancialDetailsNotFoundException(2L));

		expectProblem(this.mvc.perform(get("/api/loanApplications/2/financialDetails")), 404)
			.andExpect(jsonPath("$.detail").value("Loan application 2 has no financial details"));
	}

	@Test
	@DisplayName("LP-20 TC-17.1 Reading details of an application that doesn't exist is a 404 naming the application")
	void readingForAnUnknownApplication() throws Exception {
		given(this.service.get(999L)).willThrow(new LoanApplicationNotFoundException(999L));

		expectProblem(this.mvc.perform(get("/api/loanApplications/999/financialDetails")), 404)
			.andExpect(jsonPath("$.detail").value("No loan application with id 999"));
	}

	private ResultActions record(String body) throws Exception {
		return this.mvc.perform(put(PATH).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private void expectAccepted(String body) throws Exception {
		given(this.service.replace(eq(1L), any())).willReturn(result(FinancialDetailsExamples.W1_ANSWER, true));

		record(body).andExpect(status().isCreated());
	}

	/** A 400 whose detail has this problem, before the service is called. */
	private ResultActions expectRefused(String body, String problem) throws Exception {
		ResultActions result = expectProblem(record(body), 400)
			.andExpect(jsonPath("$.detail").value(containsString(problem)));
		then(this.service).should(never()).replace(anyLong(), any());
		return result;
	}

	private static ResultActions expectProblem(ResultActions result, int status) throws Exception {
		return result.andExpect(status().is(status))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(status));
	}

	private static FinancialDetailsResult result(String json, boolean created) {
		return new FinancialDetailsResult(FinancialDetailsExamples.details(json), created);
	}

}
