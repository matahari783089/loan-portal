package com.example.loanportal;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LP-4 TC-10.4 (AC-10, D-6): {@link CurrentUser} reads the caller's roles from Spring Security's context, keeping only
 * the four, so the service's role check sees what the filter chain saw. Plain JUnit; the context is cleared after
 * each test.
 */
class CurrentUserTest {

	private final CurrentUser currentUser = new CurrentUser();

	@AfterEach
	void clearContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	@DisplayName("LP-4 TC-10.4 A signed-in token with ROLE_ASSESSOR and ROLE_offline_access gives exactly ASSESSOR")
	void signedInRolesAreTheFour() {
		Jwt jwt = Jwt.withTokenValue("test-token").header("alg", "RS256").subject("test-user").build();
		SecurityContextHolder.getContext()
			.setAuthentication(new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_ASSESSOR"),
					new SimpleGrantedAuthority("ROLE_offline_access"))));

		assertThat(this.currentUser.roles()).containsExactly(UserRole.ASSESSOR);
	}

	@Test
	@DisplayName("LP-4 TC-10.4 With nobody signed in, the roles are empty")
	void nobodySignedInHasNoRoles() {
		SecurityContextHolder.clearContext();

		assertThat(this.currentUser.roles()).isEmpty();
	}

}
