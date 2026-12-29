package com.example.loanportal.loan.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import org.jspecify.annotations.Nullable;

/**
 * A loan application. Its status changes only through {@link #changeStatus}, after {@code LoanWorkflow} has decided the
 * change (LP-2); its details change only while it is a Draft.
 */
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

	/** Set on creation, on every change of details and on every status change; the expiry job reads it (D-16). */
	@Column(nullable = false)
	private Instant lastChangedAt;

	/** The Withdrawn application this Draft was reinstated from, if any (D-8). */
	@Column(updatable = false)
	private @Nullable Long reinstatedFromId;

	/** Optimistic locking: of two changes read at the same version, the second fails (D-5). */
	@Version
	private long version;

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
		this.lastChangedAt = createdAt;
	}

	/** A new Draft with this application's details, linked to it (D-8). */
	public LoanApplication reinstate(Instant now) {
		LoanApplication draft = new LoanApplication(this.applicantName, this.email, this.amount, this.termMonths,
				LoanStatus.DRAFT, now);
		draft.reinstatedFromId = this.id;
		return draft;
	}

	public void updateDetails(String applicantName, String email, BigDecimal amount, int termMonths, Instant now) {
		this.applicantName = applicantName;
		this.email = email;
		this.amount = amount;
		this.termMonths = termMonths;
		this.lastChangedAt = now;
	}

	/**
	 * Its financial details were recorded, which counts as a change to the application (LP-20 AC-5, D-3). The time always
	 * changes, by a microsecond when the clock hasn't moved: otherwise Hibernate would have nothing to update and not raise
	 * the version, and a concurrent change would go unnoticed.
	 */
	public void detailsRecorded(Instant now) {
		this.lastChangedAt = now.equals(this.lastChangedAt) ? now.plus(1, ChronoUnit.MICROS) : now;
	}

	/** Only for a change {@code LoanWorkflow} has decided, recorded in the history in the same transaction. */
	public void changeStatus(LoanStatus status, Instant now) {
		this.status = status;
		this.lastChangedAt = now;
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

	public Instant getLastChangedAt() {
		return this.lastChangedAt;
	}

	public @Nullable Long getReinstatedFromId() {
		return this.reinstatedFromId;
	}

	public long getVersion() {
		return this.version;
	}

}
