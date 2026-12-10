package com.example.loanportal.loan.mapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;

import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;

import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

class LoanApplicationMapperTest {

	private final LoanApplicationMapper mapper = Mappers.getMapper(LoanApplicationMapper.class);

	@Test
	void mapsEveryFieldOfTheEntity() {
		LoanApplicationResponse response = this.mapper.toResponse(entity(LoanStatus.SUBMITTED));

		assertThat(response).isEqualTo(new LoanApplicationResponse(42L, "Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, com.example.loanportal.api.model.LoanStatus.SUBMITTED,
				OffsetDateTime.parse("2026-11-19T10:00:00Z")));
	}

	@ParameterizedTest
	@EnumSource(LoanStatus.class)
	void mapsEachStatusByName(LoanStatus status) {
		LoanApplicationResponse response = this.mapper.toResponse(entity(status));

		assertThat(response.getStatus().name()).isEqualTo(status.name());
	}

	@Test
	void returnsNullForNullEntity() {
		assertThat(this.mapper.toResponse(null)).isNull();
	}

	private static LoanApplication entity(LoanStatus status) {
		LoanApplication entity = new LoanApplication("Ada King", "ada@example.com", new BigDecimal("25000.00"), 48,
				status, Instant.parse("2026-11-19T10:00:00Z"));
		ReflectionTestUtils.setField(entity, "id", 42L);
		return entity;
	}

}
