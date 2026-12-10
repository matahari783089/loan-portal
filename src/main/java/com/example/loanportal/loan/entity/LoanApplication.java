package com.example.loanportal.loan.entity;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
public class LoanApplication {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 100)
	private String applicantName;

	@Column(nullable = false)
	private String email;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Column(nullable = false)
	private int termMonths;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private LoanStatus status;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	protected LoanApplication() {
	}

	public LoanApplication(String applicantName, String email, BigDecimal amount, int termMonths, LoanStatus status,
			Instant createdAt) {
		this.applicantName = applicantName;
		this.email = email;
		this.amount = amount;
		this.termMonths = termMonths;
		this.status = status;
		this.createdAt = createdAt;
	}

	public void updateDetails(String applicantName, String email, BigDecimal amount, int termMonths) {
		this.applicantName = applicantName;
		this.email = email;
		this.amount = amount;
		this.termMonths = termMonths;
	}

	public Long getId() {
		return this.id;
	}

	public String getApplicantName() {
		return this.applicantName;
	}

	public String getEmail() {
		return this.email;
	}

	public BigDecimal getAmount() {
		return this.amount;
	}

	public int getTermMonths() {
		return this.termMonths;
	}

	public LoanStatus getStatus() {
		return this.status;
	}

	public Instant getCreatedAt() {
		return this.createdAt;
	}

}
