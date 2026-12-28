package com.example.loanportal;

import java.time.Clock;
import java.time.ZoneId;

import com.example.loanportal.loan.repository.LoanApplicationRepository;
import com.example.loanportal.loan.service.ApplicationExpiryJob;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

/**
 * The one {@code @SpringBootTest}: the whole application context. It runs on a random port because LP-4 TC-5.4
 * (AC-5, D-5, error dispatches) needs a real servlet container, which forwards a failed request to Spring Boot's
 * error page; {@code @WebMvcTest} and MockMvc never make that forward. The database is the default in-memory H2.
 * {@link LoanApplicationRepository} is mocked only for TC-5.4, to make the list fail; Flyway still runs the
 * migrations and Hibernate still validates the schema at startup. Because it is mocked for the whole context, the
 * Spring Data repository's queries aren't built or checked here; {@code LoanApplicationRepositoryTest}, the
 * repository's {@code @DataJpaTest}, checks them. TC-5.4's token is signed with the test key and
 * checked by {@link TestTokens#decoder()} ({@link TestDecoder}), so Keycloak need not run; the application keeps its
 * own {@link Clock}.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class LoanPortalApplicationTests {

	/** The message TC-5.4's repository failure carries, which the response must not show. */
	private static final String FAILURE_MESSAGE = "TC-5.4: the repository fails";

	@LocalServerPort
	private int port;

	/** Mocked for TC-5.4 only; the other tests here don't use the repository. */
	@MockitoBean
	private LoanApplicationRepository repository;

	@Test
	void contextLoads() {
	}

	@Test
	@DisplayName("LP-2 TC-38.1 The application's clock is in the lender's time zone, Australia/Sydney")
	void clockIsInSydneyTime(@Autowired Clock clock) {
		assertThat(clock.getZone()).isEqualTo(ZoneId.of("Australia/Sydney"));
	}

	@Test
	@DisplayName("LP-2 TC-28.8 The expiry job runs at 03:00 every day, in the lender's time zone")
	void expiryJobRunsAtThreeInTheLendersTimeZone(@Autowired Environment environment) throws Exception {
		Scheduled scheduled = ApplicationExpiryJob.class.getMethod("run").getAnnotation(Scheduled.class);

		assertThat(environment.getProperty("loanportal.expiry.cron")).isEqualTo("0 0 3 * * *");
		assertThat(environment.resolvePlaceholders(scheduled.zone())).isEqualTo("Australia/Sydney");
	}

	@Test
	@DisplayName("LP-4 TC-5.4 A read-only caller whose list request fails with an unhandled exception gets 500, not 403")
	void unhandledFailureAfterTheChainLetTheRequestInIs500() {
		given(this.repository.findInStatuses(any()))
			.willThrow(new IllegalStateException(FAILURE_MESSAGE));

		ResponseEntity<String> response = RestClient.create("http://localhost:" + this.port)
			.get()
			.uri("/api/loanApplications")
			.accept(MediaType.APPLICATION_JSON)
			.header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.sign(TestTokens.validClaims("READ_ONLY")))
			.retrieve()
			.onStatus(status -> true, (request, failed) -> {
			})
			.toEntity(String.class);

		assertThat(response.getStatusCode().value()).isNotEqualTo(403).isEqualTo(500);
		// The request reached the repository, so the 500 comes from its failure, not from the token or the role.
		then(this.repository).should().findInStatuses(any());
		// Spring Boot's error JSON for the forwarded request (D-5), not the filter chain's 403 problem detail.
		assertThat(response.getBody()).contains("\"status\":500")
			.contains("\"path\":\"/api/loanApplications\"")
			.doesNotContain("Your role may not use this endpoint")
			// Nothing of the exception reaches the caller: not its message, its class or a stack trace.
			.doesNotContain(FAILURE_MESSAGE)
			.doesNotContain("the repository fails")
			.doesNotContain("IllegalStateException")
			.doesNotContain("trace");
	}

	/** The test key's decoder (D-2) wins over the application's, which would fetch Keycloak's key set. */
	@TestConfiguration(proxyBeanMethods = false)
	static class TestDecoder {

		@Bean
		@Primary
		JwtDecoder testJwtDecoder() {
			return TestTokens.decoder();
		}

	}

}
