package com.example.loanportal.loan.mapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.ActorRole;
import com.example.loanportal.loan.entity.LoanAction;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.entity.LoanStatusChange;
import com.example.loanportal.loan.entity.ReasonCode;
import com.example.loanportal.loan.entity.StatusChangeAction;
import com.example.loanportal.loan.service.ActionOption;
import com.example.loanportal.loan.service.ActionRequest;
import com.example.loanportal.loan.service.ConditionResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mapstruct.factory.Mappers;

import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class LoanApplicationMapperTest {

	private final LoanApplicationMapper mapper = Mappers.getMapper(LoanApplicationMapper.class);

	@Test
	void statusChangeIsMappedWithItsRoleEvidenceAndTimeInUtc() {
		var row = new LoanStatusChange(42L, LoanStatus.CONTRACT_SENT, LoanStatus.CONTRACT_SIGNED,
				StatusChangeAction.RECORD_SIGNATURE, ActorRole.APPLICANT, null, null, LocalDate.parse("2026-12-12"),
				"CT-1001", Instant.parse("2026-12-15T09:00:00Z"));

		var change = this.mapper.toStatusChange(row);

		assertThat(change.getFromStatus()).hasToString("CONTRACT_SENT");
		assertThat(change.getToStatus()).hasToString("CONTRACT_SIGNED");
		assertThat(change.getAction()).hasToString("RECORD_SIGNATURE");
		assertThat(change.getRole()).hasToString("APPLICANT");
		assertThat(change.getReasonCode()).isNull();
		assertThat(change.getSignedOn()).isEqualTo(LocalDate.parse("2026-12-12"));
		assertThat(change.getDocumentReference()).isEqualTo("CT-1001");
		assertThat(change.getChangedAt()).isEqualTo(OffsetDateTime.parse("2026-12-15T09:00:00Z"));
	}

	@ParameterizedTest(name = "{0} is returned under the same name")
	@EnumSource(StatusChangeAction.class)
	void everyRecordedActionCanBeReturned(StatusChangeAction action) {
		var row = new LoanStatusChange(42L, null, LoanStatus.DRAFT, action, ActorRole.SYSTEM, null, null, null, null,
				Instant.parse("2026-12-15T09:00:00Z"));

		assertThat(this.mapper.toStatusChange(row).getAction()).hasToString(action.name());
	}

	@Test
	void mapsEveryFieldOfTheEntity() {
		LoanApplicationResponse response = this.mapper.toResponse(entity(LoanStatus.SUBMITTED));

		assertThat(response).isEqualTo(new LoanApplicationResponse(42L, "Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, com.example.loanportal.api.model.LoanStatus.SUBMITTED,
				OffsetDateTime.parse("2026-11-19T10:00:00Z")));
	}

	@ParameterizedTest(name = "{0} filters the list as the entity's {0}")
	@EnumSource(com.example.loanportal.api.model.LoanStatus.class)
	void mapsEachStatusAListCanBeFilteredByByName(com.example.loanportal.api.model.LoanStatus status) {
		assertThat(this.mapper.toEntityStatus(status).name()).isEqualTo(status.name());
	}

	@ParameterizedTest
	@EnumSource(LoanStatus.class)
	void mapsEachStatusByName(LoanStatus status) {
		LoanApplicationResponse response = this.mapper.toResponse(entity(status));

		assertThat(response.getStatus().name()).isEqualTo(status.name());
	}

	@Test
	void mapsTheDraftAReinstatementMade() {
		LoanApplication draft = entity(LoanStatus.DRAFT);
		ReflectionTestUtils.setField(draft, "reinstatedFromId", 41L);

		assertThat(this.mapper.toResponse(draft).getReinstatedFromId()).isEqualTo(41L);
	}

	@Test
	void mapsAnActionOptionWithItsConditions() {
		ActionOption option = new ActionOption(LoanAction.WITHDRAW, ActorRole.APPLICANT,
				List.of(ReasonCode.NO_LONGER_NEEDED, ReasonCode.OTHER), false,
				List.of(ConditionResult.met("credit check"), ConditionResult.notMet("valuation", "not ordered")), false);

		assertThat(this.mapper.toActionOptions(List.of(option))).containsExactly(
				new com.example.loanportal.api.model.ActionOption(com.example.loanportal.api.model.LoanAction.WITHDRAW,
						com.example.loanportal.api.model.ActorRole.APPLICANT, false,
						List.of(com.example.loanportal.api.model.ReasonCode.NO_LONGER_NEEDED,
								com.example.loanportal.api.model.ReasonCode.OTHER),
						false,
						List.of(new com.example.loanportal.api.model.ConditionResult("credit check", true),
								new com.example.loanportal.api.model.ConditionResult("valuation", false)
									.reason("not ordered"))));
	}

	@ParameterizedTest
	@EnumSource(value = LoanAction.class, names = "EXPIRE", mode = EnumSource.Mode.EXCLUDE)
	void mapsEachActionUsersCanAskForByName(LoanAction action) {
		assertThat(this.mapper.toApiAction(action).name()).isEqualTo(action.name());
	}

	@Test
	void expireHasNoApiAction() {
		assertThatIllegalArgumentException().isThrownBy(() -> this.mapper.toApiAction(LoanAction.EXPIRE));
	}

	@Test
	void mapsAnActionRequest() {
		var request = new com.example.loanportal.api.model.ActionRequest(
				com.example.loanportal.api.model.LoanAction.RECORD_SIGNATURE)
			.reasonText("Signed at the branch")
			.signedOn(LocalDate.of(2026, 12, 12))
			.documentReference("CT-1001");

		assertThat(this.mapper.toActionRequest(request)).isEqualTo(new ActionRequest(LoanAction.RECORD_SIGNATURE, null,
				"Signed at the branch", LocalDate.of(2026, 12, 12), "CT-1001"));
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
