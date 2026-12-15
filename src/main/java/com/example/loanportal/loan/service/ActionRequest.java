package com.example.loanportal.loan.service;

import java.time.LocalDate;

import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.ReasonCode;
import org.jspecify.annotations.Nullable;

/**
 * An action asked for, with its reason and, for {@code RECORD_SIGNATURE}, its evidence (LP-2 "Inputs and
 * validation"). {@link LoanWorkflow} checks which fields the action accepts or needs.
 */
public record ActionRequest(@Nullable LoanAction action, @Nullable ReasonCode reasonCode, @Nullable String reasonText,
		@Nullable LocalDate signedOn, @Nullable String documentReference) {

}
