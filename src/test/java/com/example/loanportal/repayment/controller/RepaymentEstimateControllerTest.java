package com.example.loanportal.repayment.controller;

import com.example.loanportal.SecurityConfiguration;
import com.example.loanportal.TestSecurityConfiguration;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-level test cases from {@code docs/specs/LP-3-repayment-calculator/test-cases.md}. The calculator is a pure
 * function with no dependencies, so the real one is used rather than a mock: several cases expect computed values.
 * Numbers in responses are checked as JSON text, because {@code jsonPath(...).value(...)} would parse them as
 * {@code double} (D-5).
 */
@WebMvcTest(RepaymentEstimateController.class)
@Import({ RepaymentCalculator.class, SecurityConfiguration.class, TestSecurityConfiguration.class })
class RepaymentEstimateControllerTest {

	private static final String PATH = "/api/repaymentEstimates?";

	@Autowired
	private MockMvc mvc;

	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', textBlock = """
			LP-3 TC-5.1 amount missing                      | annualRate=6.5&termMonths=48                | amount
			LP-3 TC-5.2 annualRate missing                  | amount=25000&termMonths=48                  | annualRate
			LP-3 TC-5.3 termMonths missing                  | amount=25000&annualRate=6.5                 | termMonths
			LP-3 TC-16.1 $1 at 0% over 360 months too small | amount=1.00&annualRate=0&termMonths=360     | too small for the term
			LP-3 TC-16.2 $0.01 at 0% for 6 months too small | amount=0.01&annualRate=0&termMonths=6       | too small for the term
			""")
	void badRequestWithDetail(String testCase, String query, String detail) throws Exception {
		this.mvc.perform(get(PATH + query))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.detail").value(containsString(detail)));
	}

	/**
	 * Each 400 names the field and the rule it breaks (D-7). Checking only the status let a generic "Validation
	 * failure" through for all of these.
	 */
	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', textBlock = """
			LP-3 TC-6.1 amount 0                | amount=0&annualRate=6.5&termMonths=48            | amount must be at least 0.01
			LP-3 TC-6.2 amount -1.00            | amount=-1.00&annualRate=6.5&termMonths=48        | amount must be at least 0.01
			LP-3 TC-7.1 rate -0.01              | amount=25000&annualRate=-0.01&termMonths=48      | annualRate must be at least 0
			LP-3 TC-7.2 rate 25.01              | amount=25000&annualRate=25.01&termMonths=48      | annualRate must be at most 25
			LP-3 TC-8.1 term 5                  | amount=25000&annualRate=6.5&termMonths=5         | termMonths must be at least 6
			LP-3 TC-8.2 term 361                | amount=25000&annualRate=6.5&termMonths=361       | termMonths must be at most 360
			LP-3 TC-8.3 term 12.5               | amount=25000&annualRate=6.5&termMonths=12.5      | 'termMonths'
			LP-3 TC-6.7 amount 100,000,000.01   | amount=100000000.01&annualRate=6.5&termMonths=48 | amount must be at most 100000000
			LP-3 TC-9.1 amount 100.001          | amount=100.001&annualRate=6.5&termMonths=48      | amount must be a multiple of 0.01
			LP-3 TC-9.2 rate 6.505              | amount=25000&annualRate=6.505&termMonths=48      | annualRate must be a multiple of 0.01
			""")
	void badRequest(String testCase, String query, String detail) throws Exception {
		this.mvc.perform(get(PATH + query))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.detail").value(containsString(detail)));
	}

	/**
	 * The echoed amount and rate always have 2 decimals, and the Day 5 fields are left out, not sent as null (D-8).
	 */
	@ParameterizedTest(name = "{0}")
	@CsvSource(delimiter = '|', textBlock = """
			LP-3 TC-6.3 W-8 above the loan application limit | amount=600000&annualRate=6.59&termMonths=360 | "amount":600000.00,"annualRate":6.59,"termMonths":360,"monthlyRepayment":3827.99
			LP-3 TC-7.3 W-3 rate 0 is accepted               | amount=10000&annualRate=0&termMonths=12      | "amount":10000.00,"annualRate":0.00,"termMonths":12,"monthlyRepayment":833.33
			LP-3 TC-7.4 W-6 rate 25 is accepted              | amount=500000&annualRate=25&termMonths=360   | "amount":500000.00,"annualRate":25.00,"termMonths":360,"monthlyRepayment":10422.89
			LP-3 TC-8.4 W-4 term 6 is accepted               | amount=1000&annualRate=0&termMonths=6        | "amount":1000.00,"annualRate":0.00,"termMonths":6,"monthlyRepayment":166.67
			LP-3 TC-8.5 W-2 term 360 is accepted             | amount=300000&annualRate=6.59&termMonths=360 | "amount":300000.00,"annualRate":6.59,"termMonths":360,"monthlyRepayment":1914.00
			LP-3 TC-6.6 W-10 amount 100,000,000 is accepted  | amount=100000000&annualRate=0&termMonths=8   | "amount":100000000.00,"annualRate":0.00,"termMonths":8,"monthlyRepayment":12500000.00
			""")
	void estimate(String testCase, String query, String expectedJson) throws Exception {
		this.mvc.perform(get(PATH + query))
			.andExpect(status().isOk())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
			.andExpect(content().string("{" + expectedJson + "}"))
			.andExpect(content().string(not(containsString("finalRepayment"))));
	}

	/**
	 * A short parameter with a huge exponent is rejected at once, not after minutes of CPU (AC-15, D-10).
	 */
	@ParameterizedTest(name = "{0}")
	@Timeout(value = 5, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
	@CsvSource(delimiter = '|', textBlock = """
			LP-3 TC-15.1 amount 1E999999999     | amount=1E999999999&annualRate=6.5&termMonths=48
			LP-3 TC-15.2 annualRate 1E999999999 | amount=25000&annualRate=1E999999999&termMonths=48
			""")
	void hugeExponentRejectedQuickly(String testCase, String query) throws Exception {
		this.mvc.perform(get(PATH + query))
			.andExpect(status().isBadRequest())
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
	}

}
