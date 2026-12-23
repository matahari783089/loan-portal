package com.example.loanportal;

import java.util.EnumSet;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * The signed-in caller's roles, from Spring Security's context (LP-4 D-6). A component of its own so the service can
 * check an action's role, and its tests can set the roles with Mockito.
 */
@Component
public class CurrentUser {

	/** The caller's roles among the four; empty when nobody is signed in, as for the expiry job. */
	public Set<UserRole> roles() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		Set<UserRole> roles = EnumSet.noneOf(UserRole.class);
		if (authentication == null) {
			return roles;
		}
		for (GrantedAuthority granted : authentication.getAuthorities()) {
			for (UserRole role : UserRole.values()) {
				if (role.authority().equals(granted.getAuthority())) {
					roles.add(role);
				}
			}
		}
		return roles;
	}

	/**
	 * The signed-in caller's username: the token's {@code preferred_username}, or its {@code sub} without one, at most
	 * 255 characters; null when nobody is signed in (LP-4 AC-16, D-13).
	 *
	 * <p>Skeleton (LP-4 task 10): throws until task 13.
	 */
	public @Nullable String username() {
		throw new UnsupportedOperationException("LP-4 task 13");
	}

}
