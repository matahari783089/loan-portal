package com.example.loanportal;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LP-4 TC-14.3 (AC-14, D-11): {@code loanportal.approval.manager-limit} is checked at startup, greater than zero and at
 * most two decimal places, and an invalid value stops the app naming the setting, as {@code loanportal.time-zone}
 * does (LP-2 TC-39.1, in {@link ClockConfigurationTest}).
 */
class ApprovalLimitSettingTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
		.withUserConfiguration(ClockConfiguration.class)
		.withPropertyValues("loanportal.time-zone=Australia/Sydney");

	@ParameterizedTest(name = "LP-4 TC-14.3 A manager limit of {0} stops the app, naming loanportal.approval.manager-limit")
	@ValueSource(strings = { "0", "-1", "100.001" })
	void invalidLimitStopsTheApp(String limit) {
		this.runner.withPropertyValues("loanportal.approval.manager-limit=" + limit).run(context -> {
			assertThat(context).as("the app with a limit of " + limit).hasFailed();
			StringBuilder messages = new StringBuilder();
			for (Throwable t = context.getStartupFailure(); t != null; t = t.getCause()) {
				messages.append(t.getMessage()).append('\n');
			}
			assertThat(messages).as("the startup errors").contains("loanportal.approval.manager-limit");
		});
	}

	@Test
	@DisplayName("LP-4 TC-14.3 The default manager limit, 250000.00, starts the app with that limit")
	void defaultLimitStarts() {
		this.runner.withPropertyValues("loanportal.approval.manager-limit=250000.00").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(LoanPortalProperties.class).approval().managerLimit())
				.isEqualTo(new BigDecimal("250000.00"));
		});
	}

}
