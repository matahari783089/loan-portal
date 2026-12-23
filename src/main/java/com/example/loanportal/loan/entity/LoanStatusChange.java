package com.example.loanportal.loan.entity;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import org.jspecify.annotations.Nullable;

/**
 * One status change of a loan application (LP-2 D-11, AC-25). Rows are only ever inserted: the class has no methods
 * that change it, and nothing updates or deletes them.
 */
@Entity
public class LoanStatusChange {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, updatable = false)
	private Long loanApplicationId;

	/** Empty for the entry that created the application. */
	@Enumerated(EnumType.STRING)
	@Column(length = 20, updatable = false)
	private @Nullable LoanStatus fromStatus;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20, updatable = false)
	private LoanStatus toStatus;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30, updatable = false)
	private StatusChangeAction action;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20, updatable = false)
	private ActorRole actorRole;

	@Enumerated(EnumType.STRING)
	@Column(length = 30, updatable = false)
	private @Nullable ReasonCode reasonCode;

	@Column(length = 500, updatable = false)
	private @Nullable String reasonText;

	@Column(updatable = false)
	private @Nullable LocalDate signedOn;

	@Column(length = 100, updatable = false)
	private @Nullable String documentReference;

	@Column(nullable = false, updatable = false)
	private Instant changedAt;

	/** The signed-in caller's username (LP-4 D-13); null for the expiry job and for rows from before LP-4 part 2. */
	@Column(length = 255, updatable = false)
	private @Nullable String changedBy;

	protected LoanStatusChange() {
	}

	public LoanStatusChange(Long loanApplicationId, @Nullable LoanStatus fromStatus, LoanStatus toStatus,
			StatusChangeAction action, ActorRole actorRole, @Nullable ReasonCode reasonCode,
			@Nullable String reasonText, @Nullable LocalDate signedOn, @Nullable String documentReference,
			Instant changedAt) {
		this.loanApplicationId = loanApplicationId;
		this.fromStatus = fromStatus;
		this.toStatus = toStatus;
		this.action = action;
		this.actorRole = actorRole;
		this.reasonCode = reasonCode;
		this.reasonText = reasonText;
		this.signedOn = signedOn;
		this.documentReference = documentReference;
		this.changedAt = changedAt;
	}

	/** A change made by a signed-in caller, or by nobody for the expiry job (LP-4 AC-16, D-13). */
	public LoanStatusChange(Long loanApplicationId, @Nullable LoanStatus fromStatus, LoanStatus toStatus,
			StatusChangeAction action, ActorRole actorRole, @Nullable ReasonCode reasonCode,
			@Nullable String reasonText, @Nullable LocalDate signedOn, @Nullable String documentReference,
			Instant changedAt, @Nullable String changedBy) {
		this(loanApplicationId, fromStatus, toStatus, action, actorRole, reasonCode, reasonText, signedOn,
				documentReference, changedAt);
		this.changedBy = changedBy;
	}

	/** An entry with no reason or evidence, such as {@code CREATE}. */
	public static LoanStatusChange of(Long loanApplicationId, @Nullable LoanStatus fromStatus, LoanStatus toStatus,
			StatusChangeAction action, ActorRole actorRole, Instant changedAt) {
		return new LoanStatusChange(loanApplicationId, fromStatus, toStatus, action, actorRole, null, null, null, null,
				changedAt);
	}

	public Long getId() {
		return this.id;
	}

	public Long getLoanApplicationId() {
		return this.loanApplicationId;
	}

	public @Nullable LoanStatus getFromStatus() {
		return this.fromStatus;
	}

	public LoanStatus getToStatus() {
		return this.toStatus;
	}

	public StatusChangeAction getAction() {
		return this.action;
	}

	public ActorRole getActorRole() {
		return this.actorRole;
	}

	public @Nullable ReasonCode getReasonCode() {
		return this.reasonCode;
	}

	public @Nullable String getReasonText() {
		return this.reasonText;
	}

	public @Nullable LocalDate getSignedOn() {
		return this.signedOn;
	}

	public @Nullable String getDocumentReference() {
		return this.documentReference;
	}

	public Instant getChangedAt() {
		return this.changedAt;
	}

	public @Nullable String getChangedBy() {
		return this.changedBy;
	}

}
