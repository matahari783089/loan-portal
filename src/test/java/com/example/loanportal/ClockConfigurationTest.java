package com.example.loanportal;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression for INC-36: every time column is {@code TIMESTAMP(6)}, so the application's clock must not be more precise
 * than a microsecond: a finer time is rounded when stored, so the stored time differs from the one the service
 * compared or returned.
 */
class ClockConfigurationTest {

	@Test
	@DisplayName("AC-28 Every instant from the application clock is in whole microseconds, as the database stores it")
	void instantsAreWholeMicroseconds() {
		Clock clock = ClockConfiguration.inZone(ZoneId.of("Australia/Sydney"));
		for (int i = 0; i < 1000; i++) {
			Instant now = clock.instant();
			assertThat(now.getNano() % 1000).as("nanoseconds of %s", now).isZero();
		}
	}

	@Test
	@DisplayName("LP-2 TC-39.1 A time zone setting that isn't a known zone stops the app, naming the setting")
	void unknownTimeZoneStopsTheApp() {
		new ApplicationContextRunner().withUserConfiguration(ClockConfiguration.class)
			.withPropertyValues("loanportal.time-zone=Australia/Sidney")
			.run(context -> {
				assertThat(context).hasFailed();
				StringBuilder messages = new StringBuilder();
				for (Throwable t = context.getStartupFailure(); t != null; t = t.getCause()) {
					messages.append(t.getMessage()).append('\n');
				}
				assertThat(messages).as("the startup errors").contains("loanportal.time-zone");
			});
	}

}
