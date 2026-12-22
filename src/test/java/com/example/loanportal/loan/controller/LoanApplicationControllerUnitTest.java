package com.example.loanportal.loan.controller;

import java.math.BigDecimal;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;

import com.example.loanportal.api.model.LoanApplicationRequest;
import com.example.loanportal.api.model.LoanApplicationResponse;
import com.example.loanportal.loan.exception.LoanApplicationNotFoundException;
import com.example.loanportal.loan.service.LoanApplicationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

/**
 * Calls the controller methods directly, without Spring. HTTP mapping, validation
 * and error responses are covered by {@link LoanApplicationControllerTest}.
 */
@ExtendWith(MockitoExtension.class)
class LoanApplicationControllerUnitTest {

	private static final LoanApplicationRequest REQUEST = new LoanApplicationRequest("Ada King",
			"ada@example.com", new BigDecimal("25000.00"), 48);

	private static final LoanApplicationResponse RESPONSE = new LoanApplicationResponse(42L, "Ada King",
			"ada@example.com", new BigDecimal("25000.00"), 48, com.example.loanportal.api.model.LoanStatus.SUBMITTED,
			OffsetDateTime.parse("2026-11-19T10:00:00Z"));

	@Mock
	private LoanApplicationService service;

	private LoanApplicationController controller;

	@BeforeEach
	void setUp() {
		this.controller = new LoanApplicationController(this.service);
	}

	@Test
	void createReturnsCreatedWithLocationAndBody() {
		given(this.service.create(REQUEST)).willReturn(RESPONSE);

		ResponseEntity<LoanApplicationResponse> result = this.controller.createLoanApplication(REQUEST);

		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(result.getHeaders().getLocation()).isEqualTo(URI.create("/api/loanApplications/42"));
		assertThat(result.getBody()).isEqualTo(RESPONSE);
	}

	@Test
	void getReturnsOkWithServiceResult() {
		given(this.service.get(42L)).willReturn(RESPONSE);

		ResponseEntity<LoanApplicationResponse> result = this.controller.getLoanApplication(42L);

		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(result.getBody()).isEqualTo(RESPONSE);
	}

	@Test
	void updateReturnsOkWithServiceResult() {
		given(this.service.update(42L, REQUEST)).willReturn(RESPONSE);

		ResponseEntity<LoanApplicationResponse> result = this.controller.updateLoanApplication(42L, REQUEST);

		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(result.getBody()).isEqualTo(RESPONSE);
		then(this.service).should().update(42L, REQUEST);
	}

	@Test
	void listReturnsOkWithServiceResult() {
		given(this.service.listLoanApplications(null)).willReturn(List.of(RESPONSE));

		ResponseEntity<List<LoanApplicationResponse>> result = this.controller.listLoanApplications(null);

		assertThat(result.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(result.getBody()).containsExactly(RESPONSE);
	}

	@Test
	void serviceExceptionsPropagate() {
		given(this.service.get(7L)).willThrow(new LoanApplicationNotFoundException(7L));

		assertThatExceptionOfType(LoanApplicationNotFoundException.class)
			.isThrownBy(() -> this.controller.getLoanApplication(7L));
	}

}
