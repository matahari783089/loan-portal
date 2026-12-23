package com.example.loanportal;

import java.util.Set;

import org.jspecify.annotations.Nullable;

/**
 * Who asks for an action: the caller's roles and username, or the system for the expiry job (LP-4 D-12). The service's
 * one method that performs every action takes one, so no path reaches a status change without the role checks.
 *
 * @param roles the caller's roles among the four; empty for the system
 * @param username the signed-in caller's username (D-13); null for the system
 */
public record Caller(Set<UserRole> roles, @Nullable String username) {

	/** The expiry job: no roles and no username, so only the System role's {@code EXPIRE} is permitted. */
	public static final Caller SYSTEM = new Caller(Set.of(), null);

	public Caller {
		roles = Set.copyOf(roles);
	}

}
