package com.example.loanportal.loan.exception;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.web.ErrorResponseException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression for INC-35: a workflow exception's extra properties must not reuse a member name RFC 9457 reserves, or
 * the problem detail's JSON has that key twice (AC-8, AC-18, AC-23, AC-24).
 */
class ProblemDetailPropertiesTest {

	private static final Set<String> RFC_9457_MEMBERS = Set.of("type", "title", "status", "detail", "instance");

	static Stream<ErrorResponseException> workflowExceptions() {
		var unmet = new java.util.LinkedHashMap<String, String>();
		unmet.put("credit check", "not run");
		return Stream.of(
				new ActionNotAllowedException(LoanAction.APPROVE, LoanStatus.DRAFT, List.of(LoanAction.SUBMIT)),
				new ConditionsNotMetException(LoanAction.APPROVE, unmet),
				new InvalidActionInputException("reasonCode", "is required"));
	}

	@ParameterizedTest
	@MethodSource("workflowExceptions")
	@DisplayName("AC-8, AC-18, AC-23, AC-24 No workflow exception reuses an RFC 9457 member name (INC-35)")
	void propertiesDontReuseReservedMemberNames(ErrorResponseException ex) {
		assertThat(ex.getBody().getProperties()).isNotNull();
		assertThat(ex.getBody().getProperties().keySet()).doesNotContainAnyElementsOf(RFC_9457_MEMBERS);
	}

}
