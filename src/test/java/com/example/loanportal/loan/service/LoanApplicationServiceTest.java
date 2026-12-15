package com.example.loanportal.loan.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.entity.LoanApplication;
import com.example.loanportal.loan.entity.LoanStatus;
import com.example.loanportal.loan.exception.LoanApplicationNotEditableException;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.mapper.LoanApplicationMapper;
import com.example.loanportal.loan.repository.LoanApplicationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mapstruct.factory.Mappers;

import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
class LoanApplicationServiceTest {

	private static final Instant NOW = Instant.parse("2026-11-19T10:00:00Z");

	@Mock
	private LoanApplicationRepository repository;

	private LoanApplicationService service;

	@BeforeEach
	void setUp() {
		this.service = new LoanApplicationService(this.repository, Mappers.getMapper(LoanApplicationMapper.class),
				Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	void submitSavesApplicationAsSubmitted() {
		given(this.repository.save(any(LoanApplication.class))).willAnswer((invocation) -> {
			LoanApplication saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 42L);
			return saved;
		});

		LoanApplicationResponse response = this.service.submit(request("Ada King", "25000.00", 48));

		ArgumentCaptor<LoanApplication> captor = ArgumentCaptor.forClass(LoanApplication.class);
		then(this.repository).should().save(captor.capture());
		LoanApplication saved = captor.getValue();
		assertThat(saved.getApplicantName()).isEqualTo("Ada King");
		assertThat(saved.getAmount()).isEqualByComparingTo("25000");
		assertThat(saved.getTermMonths()).isEqualTo(48);
		assertThat(saved.getStatus()).isEqualTo(LoanStatus.SUBMITTED);
		assertThat(saved.getCreatedAt()).isEqualTo(NOW);
		assertThat(response.getId()).isEqualTo(42L);
		assertThat(response.getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.SUBMITTED);
		assertThat(response.getCreatedAt()).isEqualTo(NOW.atOffset(ZoneOffset.UTC));
	}

	@Test
	void getReturnsMappedApplication() {
		given(this.repository.findById(42L)).willReturn(Optional.of(existing(LoanStatus.CREDIT_APPROVED)));

		LoanApplicationResponse response = this.service.get(42L);

		assertThat(response).isEqualTo(new LoanApplicationResponse(42L, "Ada King", "ada@example.com",
				new BigDecimal("25000.00"), 48, com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED,
				NOW.minusSeconds(3600).atOffset(ZoneOffset.UTC)));
	}

	@Test
	void getThrowsWhenApplicationDoesNotExist() {
		given(this.repository.findById(7L)).willReturn(Optional.empty());

		assertThatExceptionOfType(LoanApplicationNotFoundException.class).isThrownBy(() -> this.service.get(7L))
			.withMessageContaining("No loan application with id 7");
	}

	@Test
	void updateThrowsWhenApplicationDoesNotExist() {
		given(this.repository.findById(7L)).willReturn(Optional.empty());

		assertThatExceptionOfType(LoanApplicationNotFoundException.class)
			.isThrownBy(() -> this.service.update(7L, request("Ada King", "30000.00", 60)));
		then(this.repository).should().findById(7L);
		then(this.repository).shouldHaveNoMoreInteractions();
	}

	@Test
	void updateChangesDetailsWhileSubmitted() {
		LoanApplication existing = existing(LoanStatus.SUBMITTED);
		given(this.repository.findById(42L)).willReturn(Optional.of(existing));

		LoanApplicationResponse response = this.service.update(42L, request("Ada King", "30000.00", 60));

		assertThat(existing.getApplicantName()).isEqualTo("Ada King");
		assertThat(response.getApplicantName()).isEqualTo("Ada King");
		assertThat(response.getAmount()).isEqualByComparingTo("30000");
		assertThat(response.getTermMonths()).isEqualTo(60);
		assertThat(response.getStatus()).isEqualTo(com.example.loanportal.api.model.LoanStatus.SUBMITTED);
		assertThat(response.getCreatedAt()).isEqualTo(existing.getCreatedAt().atOffset(ZoneOffset.UTC));
	}

	@Test
	void updateIsRejectedOnceApplicationIsNoLongerSubmitted() {
		LoanApplication existing = existing(LoanStatus.CREDIT_APPROVED);
		given(this.repository.findById(42L)).willReturn(Optional.of(existing));

		assertThatExceptionOfType(LoanApplicationNotEditableException.class)
			.isThrownBy(() -> this.service.update(42L, request("Ada King", "30000.00", 60)));

		assertThat(existing.getApplicantName()).isEqualTo("Ada King");
		then(this.repository).should().findById(42L);
		then(this.repository).shouldHaveNoMoreInteractions();
	}

	@Test
	void listReturnsAllApplicationsMapped() {
		LoanApplication second = new LoanApplication("Grace Hopper", "grace@example.com", new BigDecimal("40000.00"),
				60, LoanStatus.CREDIT_APPROVED, NOW);
		ReflectionTestUtils.setField(second, "id", 43L);
		given(this.repository.findAll()).willReturn(List.of(existing(LoanStatus.SUBMITTED), second));

		List<LoanApplicationResponse> responses = this.service.listLoanApplications();

		assertThat(responses).extracting(LoanApplicationResponse::getId).containsExactly(42L, 43L);
		assertThat(responses).extracting(LoanApplicationResponse::getStatus)
			.containsExactly(com.example.loanportal.api.model.LoanStatus.SUBMITTED,
					com.example.loanportal.api.model.LoanStatus.CREDIT_APPROVED);
		assertThat(responses.get(1).getApplicantName()).isEqualTo("Grace Hopper");
	}

	@Test
	void listReturnsEmptyListWhenThereAreNoApplications() {
		given(this.repository.findAll()).willReturn(List.of());

		assertThat(this.service.listLoanApplications()).isEmpty();
	}

	private static LoanApplicationRequest request(String name, String amount, int termMonths) {
		return new LoanApplicationRequest(name, "ada@example.com", new BigDecimal(amount), termMonths);
	}

	private static LoanApplication existing(LoanStatus status) {
		LoanApplication application = new LoanApplication("Ada King", "ada@example.com", new BigDecimal("25000.00"),
				48, status, NOW.minusSeconds(3600));
		ReflectionTestUtils.setField(application, "id", 42L);
		return application;
	}

}
