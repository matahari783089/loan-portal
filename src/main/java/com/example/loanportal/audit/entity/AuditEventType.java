package com.example.loanportal.audit.entity;

/** What an audit event records (LP-4 AC-19 to AC-21). */
public enum AuditEventType {

	/** An application's status changed: created, an action, or the expiry job (AC-19). */
	STATUS_CHANGE,

	/** A signed-in caller was refused with 403 (AC-20). */
	ACCESS_DENIED,

	/** A request's bearer token was rejected with 401 (AC-21). */
	TOKEN_REJECTED

}
