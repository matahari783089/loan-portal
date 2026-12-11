package com.example.loanportal.repayment.controller;

import com.example.loanportal.api.RepaymentEstimatesApi;
import com.example.loanportal.api.model.RepaymentEstimate;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

/**
 * Implements {@link RepaymentEstimatesApi}, which is generated from {@code src/main/resources/api.yml}. Request
 * mappings and parameter validation are declared on the interface.
 */
@RestController
class RepaymentEstimateController implements RepaymentEstimatesApi {

	private final RepaymentCalculator calculator;

	RepaymentEstimateController(RepaymentCalculator calculator) {
		this.calculator = calculator;
	}

	@Override
	public ResponseEntity<RepaymentEstimate> getRepaymentEstimate(BigDecimal amount, BigDecimal annualRate,
			Integer termMonths) {
		throw new UnsupportedOperationException("Not implemented yet");
	}

}
