package com.example.loanportal;

/**
 * The caller's roles (LP-4), read from the token's realm roles under these names. Not the role an action belongs to,
 * which is LP-2's {@code ActorRole} and stays in the status history.
 */
public enum UserRole {

	LENDING_OFFICER, ASSESSOR, MANAGER, READ_ONLY;

	/** The Spring Security authority for the role, as the filter chain checks it. */
	public String authority() {
		return "ROLE_" + name();
	}

}
