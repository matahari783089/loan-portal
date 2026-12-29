package com.example.loanportal.loan.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** Something the applicant owns, and what it is worth (LP-20). */
@Entity
public class FinancialAsset extends FinancialEntry {

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private AssetType type;

	@Column(name = "asset_value", nullable = false, updatable = false, precision = 12, scale = 2)
	private BigDecimal value;

	protected FinancialAsset() {
	}

	FinancialAsset(FinancialDetails financialDetails, AssetType type, BigDecimal value) {
		super(financialDetails);
		this.type = type;
		this.value = cents(value);
	}

	public AssetType getType() {
		return this.type;
	}

	public BigDecimal getValue() {
		return this.value;
	}

}
