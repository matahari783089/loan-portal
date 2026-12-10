package com.example.loanportal.loan.mapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.LoanApplication;
import org.mapstruct.Mapper;

/**
 * Maps the {@link LoanApplication} entity to the REST models generated from
 * {@code api.yml}. MapStruct generates the implementation at compile time
 * ({@code LoanApplicationMapperImpl}) and registers it as a Spring bean.
 * <p>
 * Fields with the same name are mapped automatically, including the status enum,
 * which is matched by constant name.
 */
@Mapper(componentModel = "spring")
public interface LoanApplicationMapper {

	LoanApplicationResponse toResponse(LoanApplication entity);

	/** Timestamps are stored as {@link Instant} and returned in UTC. */
	default OffsetDateTime toOffsetDateTime(Instant instant) {
		return (instant != null) ? instant.atOffset(ZoneOffset.UTC) : null;
	}

}
