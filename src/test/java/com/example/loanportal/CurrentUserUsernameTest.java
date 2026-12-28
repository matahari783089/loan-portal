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
 * LP-4 TC-16.2 (AC-16, D-13): {@link CurrentUser#username()} is the token's {@code preferred_username}, or its
 * {@code sub} without one, at most 255 characters. Plain JUnit; the context is cleared after each test.
 */
class CurrentUserUsernameTest {

	private final CurrentUser currentUser = new CurrentUser();

	@AfterEach
	void clearContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	@DisplayName("LP-4 TC-16.2 A token with no preferred_username and sub f3b1c2d4 gives the username f3b1c2d4")
	void withoutPreferredUsernameTheSubjectIsUsed() {
		signIn(Jwt.withTokenValue("test-token").header("alg", "RS256").subject("f3b1c2d4").build());

		assertThat(this.currentUser.username()).isEqualTo("f3b1c2d4");
	}

	@Test
	@DisplayName("LP-4 TC-16.2 A preferred_username of 300 characters gives its first 255")
	void longPreferredUsernameIsCut() {
		String name = "abcdefghij".repeat(30);
		assertThat(name).hasSize(300);
		signIn(Jwt.withTokenValue("test-token")
			.header("alg", "RS256")
			.subject("f3b1c2d4")
			.claim("preferred_username", name)
			.build());

		assertThat(this.currentUser.username()).hasSize(255).isEqualTo(name.substring(0, 255));
	}

	private static void signIn(Jwt jwt) {
		SecurityContextHolder.getContext()
			.setAuthentication(new JwtAuthenticationToken(jwt, List.of(new SimpleGrantedAuthority("ROLE_ASSESSOR"))));
	}

}
