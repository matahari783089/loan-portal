package com.example.loanportal.loan.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class StatusChangeActionTest {

	@Test
	void theApiReturnsEveryRecordedActionUnderTheSameName() {
		assertThat(com.example.loanportal.api.model.StatusChangeAction.values()).extracting(Enum::name)
			.containsExactly(java.util.Arrays.stream(StatusChangeAction.values()).map(Enum::name).toArray(String[]::new));
	}

	@ParameterizedTest(name = "{0} is recorded under the same name and read back as itself")
	@EnumSource(LoanAction.class)
	void everyLoanActionCanBeRecorded(LoanAction action) {
		assertThat(StatusChangeAction.of(action).name()).isEqualTo(action.name());
		assertThat(StatusChangeAction.of(action).toLoanAction()).isEqualTo(action);
	}

	@Test
	void createAndMigratedAreTheOnlyEntriesThatAreNoWorkflowAction() {
		assertThat(StatusChangeAction.values()).filteredOn(value -> value.toLoanAction() == null)
			.containsExactly(StatusChangeAction.CREATE, StatusChangeAction.MIGRATED);
		assertThat(StatusChangeAction.values()).hasSize(LoanAction.values().length + 2);
	}

}
