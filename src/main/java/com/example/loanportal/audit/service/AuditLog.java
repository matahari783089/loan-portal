package com.example.loanportal.audit.service;

import java.time.Clock;
import java.time.Instant;

import com.example.loanportal.audit.entity.AuditEvent;
import com.example.loanportal.audit.entity.AuditEventType;
import com.example.loanportal.audit.repository.AuditEventRepository;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Records audit events (LP-4 AC-19 to AC-24, D-15 to D-17). It only ever adds events: there is no method that reads,
 * changes or deletes one. Each event's time is the instant from the application's {@link Clock}.
 */
@Service
public class AuditLog {

	private static final Logger log = LoggerFactory.getLogger(AuditLog.class);

	/** The longest path stored, the column's size (D-17, "Data"). */
	static final int MAX_PATH_LENGTH = 500;

	/** The longest reason stored, the column's size ("Data"). */
	static final int MAX_REASON_LENGTH = 200;

	private final AuditEventRepository repository;

	private final Clock clock;

	/** A new transaction for each refusal; null without a transaction manager, as in a {@code @WebMvcTest}. */
	private final @Nullable TransactionTemplate newTransaction;

	public AuditLog(AuditEventRepository repository, Clock clock,
			ObjectProvider<PlatformTransactionManager> transactionManager) {
		this.repository = repository;
		this.clock = clock;
		PlatformTransactionManager manager = transactionManager.getIfAvailable();
		this.newTransaction = (manager != null) ? requiresNew(manager) : null;
	}

	private static TransactionTemplate requiresNew(PlatformTransactionManager manager) {
		TransactionTemplate template = new TransactionTemplate(manager);
		template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		return template;
	}

	/**
	 * Records a status change in the caller's transaction, so it is stored only if the change is, and a failure to
	 * store it rolls the change back (AC-19, D-16). It must be called inside that transaction.
	 * @param username the signed-in caller's, or null for the expiry job
	 */
	@Transactional(propagation = Propagation.MANDATORY)
	public void recordStatusChange(long loanApplicationId, String action, @Nullable String fromStatus, String toStatus,
			@Nullable String username) {
		this.repository.save(AuditEvent.statusChange(now(), loanApplicationId, action, fromStatus, toStatus, username));
	}

	/**
	 * Records a refused attempt in a transaction of its own, so the refused request's rollback doesn't remove it, and
	 * never throws: a failure is logged at ERROR with the event type, method and path only, so the refusal's answer is
	 * unchanged (AC-20, AC-21, AC-23, D-17). The failure is caught outside the new transaction, so one that only shows
	 * at its commit, or that marked it rollback-only, is caught too.
	 * @param username the signed-in caller's; null for a rejected token, of which nothing is kept (AC-21)
	 * @param reason the problem detail's fixed {@code detail} text
	 */
	public void recordRefusal(AuditEventType type, @Nullable String username, String httpMethod, String path,
			String reason) {
		String storedPath = cut(path, MAX_PATH_LENGTH);
		AuditEvent event = AuditEvent.refusal(now(), type, username, httpMethod, storedPath,
				cut(reason, MAX_REASON_LENGTH));
		try {
			if (this.newTransaction != null) {
				this.newTransaction.executeWithoutResult(status -> this.repository.save(event));
			}
			else {
				this.repository.save(event);
			}
		}
		catch (RuntimeException ex) {
			// No username, token or exception message: the message may quote the values (D-17).
			log.error("Audit event {} for {} {} not recorded: {}", type, httpMethod, storedPath,
					ex.getClass().getSimpleName());
		}
	}

	private Instant now() {
		return Instant.now(this.clock);
	}

	private static String cut(String value, int maxLength) {
		return (value.length() <= maxLength) ? value : value.substring(0, maxLength);
	}

}
