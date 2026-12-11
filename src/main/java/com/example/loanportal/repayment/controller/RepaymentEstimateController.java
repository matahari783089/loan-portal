package com.example.loanportal.repayment.controller;

import com.example.loanportal.api.RepaymentEstimatesApi;
import com.example.loanportal.api.model.RepaymentEstimate;
import com.example.loanportal.repayment.service.RepaymentCalculator;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.math.RoundingMode;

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
		BigDecimal monthlyRepayment = this.calculator.monthlyRepayment(amount, annualRate, termMonths);
		// Echo the inputs with 2 decimals; UNNECESSARY can't round because @MultipleOf already allowed at most 2.
		return ResponseEntity.ok(new RepaymentEstimate(amount.setScale(2, RoundingMode.UNNECESSARY),
				annualRate.setScale(2, RoundingMode.UNNECESSARY), termMonths, monthlyRepayment));
	}

}
