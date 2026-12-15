package com.example.loanportal;

import java.time.Clock;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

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
		Clock clock = new ClockConfiguration().clock();
		for (int i = 0; i < 1000; i++) {
			Instant now = clock.instant();
			assertThat(now.getNano() % 1000).as("nanoseconds of %s", now).isZero();
		}
	}

}
