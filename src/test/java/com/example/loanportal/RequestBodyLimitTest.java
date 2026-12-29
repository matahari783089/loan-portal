package com.example.loanportal;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import com.example.loanportal.loan.service.FinancialDetailsResult;
import com.example.loanportal.loan.service.FinancialDetailsService;
import com.example.loanportal.loan.service.LoanApplicationService;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.util.unit.DataSize;

import static com.example.loanportal.UserRole.ASSESSOR;
import static com.example.loanportal.UserRole.LENDING_OFFICER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The limit on a request body's size, on every endpoint that takes a body (LP-20 AC-23, D-13). */
@WebMvcTest
@Import({ SecurityConfiguration.class, TestSecurityConfiguration.class, RepaymentCalculator.class })
class RequestBodyLimitTest {

	/** 64 KB. */
	private static final int LIMIT = 65_536;

	private static final String FINANCIAL_DETAILS = "/api/loanApplications/1/financialDetails";

	@Autowired
	private MockMvc mvc;

	@MockitoBean
	private FinancialDetailsService service;

	@MockitoBean
	private LoanApplicationService loanApplicationService;

	@ParameterizedTest(name = "{0} {1} {2} with 65,537 declared bytes of {3} is a 413, and none of them is read")
	@CsvSource(delimiter = '|', textBlock = """
			LP-20 TC-23.1 | POST | /api/loanApplications                    | application/json                  | {"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
			LP-20 TC-23.1 | PUT  | /api/loanApplications/1                  | application/json                  | {"applicantName": "Ada King", "email": "ada@example.com", "amount": 25000.00, "termMonths": 48}
			LP-20 TC-23.1 | PUT  | /api/loanApplications/1                  | application/x-www-form-urlencoded | {}
			LP-20 TC-23.1 | POST | /api/loanApplications/1/actions          | application/json                  | {"action": "SUBMIT"}
			LP-20 TC-23.1 | PUT  | /api/loanApplications/1/financialDetails | application/json                  | {}
			LP-20 TC-23.1 | PUT  | /api/loanApplications/1/financialDetails | application/x-www-form-urlencoded | {}
			""")
	void aDeclaredBodyOverTheLimitIsRefusedUnread(String id, String method, String path, String contentType, String body)
			throws Exception {
		BodyRequest[] sent = new BodyRequest[1];

		expectTooLarge(send(method, path, contentType, padded(body, LIMIT + 1), true, sent, LENDING_OFFICER));

		assertThat(sent[0].bytesRead).isZero();
		then(this.service).shouldHaveNoInteractions();
		then(this.loanApplicationService).shouldHaveNoInteractions();
	}

	/** A form too: Spring Boot's {@code FormContentFilter} would read all of it before the security chain runs. */
	@ParameterizedTest(name = "LP-20 TC-23.2 1 MB of {0} without a Content-Length is a 413, read no further than 65,537 bytes")
	@ValueSource(strings = { MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_FORM_URLENCODED_VALUE })
	void anUndeclaredBodyIsReadOnlyToTheLimit(String contentType) throws Exception {
		BodyRequest[] sent = new BodyRequest[1];

		expectTooLarge(send("PUT", FINANCIAL_DETAILS, contentType,
				padded(FinancialDetailsExamples.W1_REQUEST, 1_048_576), false, sent, LENDING_OFFICER));

		assertThat(sent[0].bytesRead).isLessThanOrEqualTo(LIMIT + 1);
		then(this.service).shouldHaveNoInteractions();
	}

	@ParameterizedTest(name = "{0} {1}, Content-Length sent: {2}, is accepted")
	@CsvSource({ "LP-20 TC-23.3, W-1 padded to 65536 bytes, true", "LP-20 TC-23.3, W-1 padded to 65536 bytes, false",
			"LP-20 TC-23.3, The largest valid details, true", "LP-20 TC-23.3, The largest valid details, false" })
	void aBodyWithinTheLimitIsAccepted(String id, String body, boolean declared) throws Exception {
		given(this.service.replace(eq(1L), any())).willReturn(new FinancialDetailsResult(
				FinancialDetailsExamples.details(FinancialDetailsExamples.W1_ANSWER), true));
		byte[] bytes = body.startsWith("W-1") ? padded(FinancialDetailsExamples.W1_REQUEST, LIMIT)
				: FinancialDetailsExamples.largest().getBytes(StandardCharsets.UTF_8);

		send("PUT", FINANCIAL_DETAILS, bytes, declared, new BodyRequest[1], LENDING_OFFICER)
			.andExpect(status().isCreated());
	}

	@Test
	@DisplayName("LP-20 TC-23.4 A body over the limit is a 401 without a token and a 403 for an assessor, not a 413")
	void aRefusedCallerIsRefusedFirst() throws Exception {
		byte[] body = padded(FinancialDetailsExamples.W1_REQUEST, LIMIT + 1);

		send("PUT", FINANCIAL_DETAILS, body, true, new BodyRequest[1]).andExpect(status().isUnauthorized());
		send("PUT", FINANCIAL_DETAILS, body, true, new BodyRequest[1], ASSESSOR).andExpect(status().isForbidden());
	}

	@ParameterizedTest(name = "LP-20 AC-23 A limit of {0} is named as {1}")
	@CsvSource({ "64KB, 64 KB", "1500B, 1500 bytes" })
	void theDetailNamesTheLimitExactly(String setting, String named) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("PUT", FINANCIAL_DETAILS);
		request.setContent(new byte[LIMIT + 1]);
		MockHttpServletResponse response = new MockHttpServletResponse();

		new RequestBodyLimitFilter(DataSize.parse(setting)).doFilter(request, response, new MockFilterChain());

		assertThat(response.getStatus()).isEqualTo(413);
		assertThat(response.getContentAsString()).contains("larger than the limit of " + named + "\"");
	}

	private static void expectTooLarge(ResultActions result) throws Exception {
		result.andExpect(status().is(413))
			.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
			.andExpect(jsonPath("$.status").value(413))
			.andExpect(jsonPath("$.detail").value(containsString("64 KB")));
	}

	/** The JSON with spaces after it, to this many bytes: still valid JSON, so only its size can be refused. */
	private static byte[] padded(String json, int size) {
		return (json + " ".repeat(size - json.length())).getBytes(StandardCharsets.UTF_8);
	}

	/**
	 * Sends the request as a caller with these roles, or without a token for none, and puts it in {@code sent}.
	 * @param declared whether it has a {@code Content-Length}; a chunked request has none
	 */
	private ResultActions send(String method, String path, byte[] body, boolean declared, BodyRequest[] sent,
			UserRole... roles) throws Exception {
		return send(method, path, MediaType.APPLICATION_JSON_VALUE, body, declared, sent, roles);
	}

	private ResultActions send(String method, String path, String contentType, byte[] body, boolean declared,
			BodyRequest[] sent, UserRole... roles) throws Exception {
		return this.mvc.perform(servletContext -> {
			BodyRequest request = new BodyRequest(servletContext, method, path, body, declared);
			request.setContentType(contentType);
			sent[0] = request;
			return (roles.length > 0) ? EndpointAccessTest.roles(roles).postProcessRequest(request) : request;
		});
	}

	/** A request that counts the bytes read from its body; MockMvc's own always declares its length. */
	private static final class BodyRequest extends MockHttpServletRequest {

		private final byte[] body;

		private final boolean declared;

		private final ServletInputStream stream;

		private int bytesRead;

		BodyRequest(ServletContext servletContext, String method, String path, byte[] body, boolean declared) {
			super(servletContext, method, path);
			this.body = body;
			this.declared = declared;
			if (declared) {
				addHeader(HttpHeaders.CONTENT_LENGTH, body.length);
			}
			this.stream = new DelegatingServletInputStream(new CountingStream(new ByteArrayInputStream(body)));
		}

		@Override
		public int getContentLength() {
			return this.declared ? this.body.length : -1;
		}

		@Override
		public long getContentLengthLong() {
			return getContentLength();
		}

		@Override
		public ServletInputStream getInputStream() {
			return this.stream;
		}

		private final class CountingStream extends InputStream {

			private final InputStream source;

			CountingStream(InputStream source) {
				this.source = source;
			}

			@Override
			public int read() throws IOException {
				int value = this.source.read();
				if (value >= 0) {
					BodyRequest.this.bytesRead++;
				}
				return value;
			}

			@Override
			public int read(byte[] buffer, int offset, int length) throws IOException {
				int count = this.source.read(buffer, offset, length);
				if (count > 0) {
					BodyRequest.this.bytesRead += count;
				}
				return count;
			}

		}

	}

}
