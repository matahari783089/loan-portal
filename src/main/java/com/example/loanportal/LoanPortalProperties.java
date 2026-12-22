package com.example.loanportal;

import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The {@code loanportal.*} settings bound at startup, so a value of the wrong type stops the app with an error that
 * names the setting (LP-2 AC-39).
 *
 * @param timeZone the lender's time zone, {@code loanportal.time-zone}: the zone of today's date and of event dates
 * such as the contract sent, and of the expiry job's cron (LP-2 D-20)
 */
@ConfigurationProperties("loanportal")
record LoanPortalProperties(ZoneId timeZone) {
}
