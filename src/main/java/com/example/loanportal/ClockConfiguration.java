package com.example.loanportal;

import java.time.Clock;
import java.time.Duration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ClockConfiguration {

	/**
	 * UTC, in whole microseconds: the precision of the {@code TIMESTAMP(6)} columns, so a time the service compares
	 * or returns is the time the database stores (INC-36).
	 */
	@Bean
	Clock clock() {
		return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1_000));
	}

}
