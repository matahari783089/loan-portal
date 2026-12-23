package com.example.loanportal;

import java.math.BigDecimal;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The {@code loanportal.*} settings bound at startup, so a value of the wrong type stops the app with an error that
 * names the setting (LP-2 AC-39).
 *
 * @param timeZone the lender's time zone, {@code loanportal.time-zone}: the zone of today's date and of event dates
 * such as the contract sent, and of the expiry job's cron (LP-2 D-20)
 * @param approval the approval settings, {@code loanportal.approval.*} (LP-4 D-11)
 */
@ConfigurationProperties("loanportal")
public record LoanPortalProperties(ZoneId timeZone, Approval approval) {

	/**
	 * The approval settings (LP-4 AC-14, D-11).
	 *
	 * <p>Skeleton (LP-4 task 10): validated at startup from task 13.
	 *
	 * @param managerLimit {@code loanportal.approval.manager-limit}: approving an application whose amount is above it
	 * needs the Manager role; dollars, greater than zero, at most two decimal places
	 */
	public record Approval(BigDecimal managerLimit) {
	}

}
