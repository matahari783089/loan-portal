package com.example.loanportal.audit.service;

import com.example.loanportal.audit.entity.AuditEventType;
import com.example.loanportal.audit.repository.AuditEventRepository;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/**
 * Records audit events (LP-4 AC-19 to AC-24, D-15 to D-17). It only ever adds events.
 *
 * <p>Skeleton (LP-4 task 10): the methods throw until task 12.
 */
@Service
public class AuditLog {

	private final AuditEventRepository repository;

	public AuditLog(AuditEventRepository repository) {
		this.repository = repository;
	}

	/**
	 * Records a status change in the caller's transaction, so it is stored only if the change is (AC-19, D-16).
	 * @param username the signed-in caller's, or null for the expiry job
	 */
	public void recordStatusChange(long loanApplicationId, String action, @Nullable String fromStatus, String toStatus,
			@Nullable String username) {
		throw new UnsupportedOperationException("LP-4 task 12");
	}

	/**
	 * Records a refused attempt in a transaction of its own, and never throws: a failure is logged, so the refusal's
	 * answer is unchanged (AC-20, AC-21, AC-23, D-17).
	 */
	public void recordRefusal(AuditEventType type, @Nullable String username, String httpMethod, String path,
			String reason) {
		throw new UnsupportedOperationException("LP-4 task 12");
	}

}
