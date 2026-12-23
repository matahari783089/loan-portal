package com.example.loanportal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The {@code loanportal.*} settings bound at startup, so a value of the wrong type stops the app with an error that
 * names the setting (LP-2 AC-39).
 *
 * @param timeZone the lender's time zone, {@code loanportal.time-zone}: the zone of today's date and of event dates
 * such as the contract sent, and of the expiry job's cron (LP-2 D-20)
 * @param approval the approval settings, {@code loanportal.approval.*} (LP-4 D-11)
 */
@ConfigurationProperties("loanportal")
public record LoanPortalProperties(ZoneId timeZone, @DefaultValue Approval approval) {

	/**
	 * The approval settings (LP-4 AC-14, D-11).
	 *
	 * @param managerLimit {@code loanportal.approval.manager-limit}: approving an application whose amount is above it
	 * needs the Manager role; dollars, greater than zero, at most two decimal places
	 */
	public record Approval(@DefaultValue("250000.00") BigDecimal managerLimit) {

		/** The setting's name, for the startup error (D-11). */
		private static final String SETTING = "loanportal.approval.manager-limit";

		/**
		 * Checks the limit at startup, so an invalid one stops the app naming the setting, and keeps it at scale 2
		 * ({@code UNNECESSARY} can't round: more than two places is refused first).
		 */
		public Approval {
			if (managerLimit.signum() <= 0 || managerLimit.stripTrailingZeros().scale() > 2) {
				throw new IllegalArgumentException(
						SETTING + " must be greater than 0 with at most 2 decimal places, but was " + managerLimit);
			}
			managerLimit = managerLimit.setScale(2, RoundingMode.UNNECESSARY);
		}

	}

}
