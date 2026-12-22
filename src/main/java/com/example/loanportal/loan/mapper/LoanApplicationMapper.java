package com.example.loanportal.loan.mapper;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;

import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.service.ActionOption;
import com.example.loanportal.loan.service.ActionRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ValueMapping;

/**
 * Maps between the entity and the service's types and the REST models generated from
 * {@code api.yml}. MapStruct generates the implementation at compile time
 * ({@code LoanApplicationMapperImpl}) and registers it as a Spring bean.
 * <p>
 * Fields with the same name are mapped automatically, including enums, which are matched
 * by constant name.
 */
@Mapper(componentModel = "spring")
public interface LoanApplicationMapper {

	LoanApplicationResponse toResponse(LoanApplication entity);

	/** The available actions, as {@code GET /api/loanApplications/{id}/actions} returns them (LP-2 D-9). */
	List<com.example.loanportal.api.model.ActionOption> toActionOptions(List<ActionOption> options);

	com.example.loanportal.api.model.ActionOption toActionOption(ActionOption option);

	/** The API's action enum leaves out {@code EXPIRE}, which {@code LoanWorkflow.options()} never lists (D-16). */
	@ValueMapping(source = "EXPIRE", target = MappingConstants.THROW_EXCEPTION)
	com.example.loanportal.api.model.LoanAction toApiAction(LoanAction action);

	/** The status history, as {@code GET /api/loanApplications/{id}/history} returns it (LP-2 D-18). */
	List<com.example.loanportal.api.model.StatusChange> toStatusChanges(List<LoanStatusChange> changes);

	@Mapping(target = "role", source = "actorRole")
	com.example.loanportal.api.model.StatusChange toStatusChange(LoanStatusChange change);

	ActionRequest toActionRequest(com.example.loanportal.api.model.ActionRequest request);

	/** The status a list is filtered by, from the API's enum to the entity's, by constant name (LP-2 D-19). */
	LoanStatus toEntityStatus(com.example.loanportal.api.model.LoanStatus status);

	/** Timestamps are stored as {@link Instant} and returned in UTC. */
	default OffsetDateTime toOffsetDateTime(Instant instant) {
		return (instant != null) ? instant.atOffset(ZoneOffset.UTC) : null;
	}

}
