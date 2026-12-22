package com.example.loanportal;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LoanPortalProperties.class)
class ClockConfiguration {

	/** The application's clock, in the lender's time zone, {@code loanportal.time-zone} (LP-2 D-20). */
	@Bean
	Clock clock(LoanPortalProperties properties) {
		return inZone(properties.timeZone());
	}

	/**
	 * A clock in the zone, for today's date and event dates (LP-2 D-20); its instants are the same in every zone, so
	 * stored and returned times stay UTC. In whole microseconds: the precision of the {@code TIMESTAMP(6)} columns,
	 * so a time the service compares or returns is the time the database stores (INC-36).
	 */
	static Clock inZone(ZoneId zone) {
		return Clock.tick(Clock.system(zone), Duration.ofNanos(1_000));
	}

}
