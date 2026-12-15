package com.example.loanportal.loan.service;

import java.time.LocalDate;
import java.util.Objects;

import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import org.jspecify.annotations.Nullable;

/**
 * What {@link LoanWorkflow} needs to know about an application to decide an action: the application itself (its status,
 * and its details for the conditions) and facts from its status history.
 *
 * @param lastAction the action that made the latest status change; {@code null} if the application was only created
 * @param statusBeforeHold the status before the latest {@code PUT_ON_HOLD}, while the application is on hold
 * @param contractSentOn the date of the latest {@code SEND_CONTRACT}, if the contract was ever sent
 * @param submitted whether its history has an entry to a status after Draft, which {@code REINSTATE} needs (D-8)
 */
public record WorkflowState(LoanApplication application, @Nullable LoanAction lastAction,
		@Nullable LoanStatus statusBeforeHold, @Nullable LocalDate contractSentOn, boolean submitted) {

	public WorkflowState {
		Objects.requireNonNull(application, "application");
	}

	public LoanStatus status() {
		return this.application.getStatus();
	}

}
