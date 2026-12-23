package com.example.loanportal.audit.entity;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import org.hibernate.annotations.Immutable;
import org.jspecify.annotations.Nullable;

/**
 * One audit event, written once and never changed (LP-4 AC-24, D-15): no setters, and {@code @Immutable} so Hibernate
 * never writes a change back. Applications and their statuses are names and ids only, so the audit log doesn't depend
 * on the loan feature's types.
 */
@Entity
@Immutable
public class AuditEvent {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Instant occurredAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false)
	private AuditEventType eventType;

	private @Nullable String username;

	private @Nullable String httpMethod;

	private @Nullable String path;

	private @Nullable Long loanApplicationId;

	private @Nullable String action;

	private @Nullable String fromStatus;

	private @Nullable String toStatus;

	private @Nullable String reason;

	protected AuditEvent() {
		// for JPA
	}

	private AuditEvent(Instant occurredAt, AuditEventType eventType, @Nullable String username,
			@Nullable String httpMethod, @Nullable String path, @Nullable Long loanApplicationId,
			@Nullable String action, @Nullable String fromStatus, @Nullable String toStatus, @Nullable String reason) {
		this.occurredAt = occurredAt;
		this.eventType = eventType;
		this.username = username;
		this.httpMethod = httpMethod;
		this.path = path;
		this.loanApplicationId = loanApplicationId;
		this.action = action;
		this.fromStatus = fromStatus;
		this.toStatus = toStatus;
		this.reason = reason;
	}

	/** A status change event (AC-19). */
	public static AuditEvent statusChange(Instant occurredAt, long loanApplicationId, String action,
			@Nullable String fromStatus, String toStatus, @Nullable String username) {
		return new AuditEvent(occurredAt, AuditEventType.STATUS_CHANGE, username, null, null, loanApplicationId, action,
				fromStatus, toStatus, null);
	}

	/** A refused attempt: {@code ACCESS_DENIED} or {@code TOKEN_REJECTED} (AC-20, AC-21). */
	public static AuditEvent refusal(Instant occurredAt, AuditEventType eventType, @Nullable String username,
			String httpMethod, String path, String reason) {
		return new AuditEvent(occurredAt, eventType, username, httpMethod, path, null, null, null, null, reason);
	}

	public Long getId() {
		return this.id;
	}

	public Instant getOccurredAt() {
		return this.occurredAt;
	}

	public AuditEventType getEventType() {
		return this.eventType;
	}

	public @Nullable String getUsername() {
		return this.username;
	}

	public @Nullable String getHttpMethod() {
		return this.httpMethod;
	}

	public @Nullable String getPath() {
		return this.path;
	}

	public @Nullable Long getLoanApplicationId() {
		return this.loanApplicationId;
	}

	public @Nullable String getAction() {
		return this.action;
	}

	public @Nullable String getFromStatus() {
		return this.fromStatus;
	}

	public @Nullable String getToStatus() {
		return this.toStatus;
	}

	public @Nullable String getReason() {
		return this.reason;
	}

}
