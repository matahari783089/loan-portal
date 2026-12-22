package com.example.loanportal;

import java.time.Clock;
import java.time.ZoneId;

import com.example.loanportal.loan.service.ApplicationExpiryJob;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
class LoanPortalApplicationTests {

	@Test
	void contextLoads() {
	}

	@Test
	@DisplayName("TC-38.1 The application's clock is in the lender's time zone, Australia/Sydney")
	void clockIsInSydneyTime(@Autowired Clock clock) {
		assertThat(clock.getZone()).isEqualTo(ZoneId.of("Australia/Sydney"));
	}

	@Test
	@DisplayName("TC-28.8 The expiry job runs at 03:00 every day, in the lender's time zone")
	void expiryJobRunsAtThreeInTheLendersTimeZone(@Autowired Environment environment) throws Exception {
		Scheduled scheduled = ApplicationExpiryJob.class.getMethod("run").getAnnotation(Scheduled.class);

		assertThat(environment.getProperty("loanportal.expiry.cron")).isEqualTo("0 0 3 * * *");
		assertThat(environment.resolvePlaceholders(scheduled.zone())).isEqualTo("Australia/Sydney");
	}

}
