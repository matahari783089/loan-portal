package com.example.loanportal.loan.entity;

/**
 * The role an action belongs to (LP-2 D-14). Recorded with each status change; checked against the caller from LP-4.
 * SYSTEM is for events from other systems, such as e-signature (LP-8) and core banking (LP-19).
 */
public enum ActorRole {

	APPLICANT, ASSESSOR, SYSTEM

}
