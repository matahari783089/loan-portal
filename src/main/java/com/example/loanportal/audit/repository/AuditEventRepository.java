package com.example.loanportal.audit.repository;

import com.example.loanportal.audit.entity.AuditEvent;

import org.springframework.data.repository.Repository;

/**
 * Writes audit events and nothing else (LP-4 AC-24, D-15): it extends {@link Repository}, not
 * {@code CrudRepository}, and declares only {@code save}, so no code can update or delete an event through it.
 */
public interface AuditEventRepository extends Repository<AuditEvent, Long> {

	AuditEvent save(AuditEvent event);

}
