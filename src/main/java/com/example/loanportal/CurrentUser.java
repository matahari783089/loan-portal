package com.example.loanportal;

import java.util.Set;

import org.springframework.stereotype.Component;

/**
 * The signed-in caller's roles, from Spring Security's context (LP-4 D-6). A component of its own so the service can
 * check an action's role, and its tests can set the roles with Mockito.
 */
@Component
public class CurrentUser {

	/** The caller's roles among the four; empty when nobody is signed in, as for the expiry job. */
	public Set<UserRole> roles() {
		// Skeleton (LP-4 task 2); task 5 reads the roles from the security context.
		throw new UnsupportedOperationException("LP-4 task 5: CurrentUser.roles()");
	}

}
