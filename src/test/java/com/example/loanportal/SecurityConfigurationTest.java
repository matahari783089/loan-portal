package com.example.loanportal;

import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * LP-4 token checks (D-2) and roles from the token (D-3), without Spring: the decoder is the test key's, with the
 * application's validators on a clock fixed at {@code 2026-12-22T00:00:00Z} ({@link TestTokens}). Each rejected token
 * differs from a valid one in one claim only.
 */
class SecurityConfigurationTest {

	private final JwtDecoder decoder = TestTokens.decoder();

	// ---- Token checks (AC-2) ----

	@Test
	@DisplayName("LP-4 TC-2.1 A token signed by another RSA key is rejected")
	void otherKeyIsRejected() {
		String token = TestTokens.sign(TestTokens.validClaims("ASSESSOR"), TestTokens.newKeyPair());

		assertThatExceptionOfType(BadJwtException.class).isThrownBy(() -> this.decoder.decode(token));
	}

	@Test
	@DisplayName("LP-4 TC-2.2 A token with another issuer is rejected")
	void otherIssuerIsRejected() {
		String token = TestTokens
			.sign(TestTokens.validClaims("ASSESSOR").issuer("http://localhost:8180/realms/another-realm"));

		assertThatExceptionOfType(JwtValidationException.class).isThrownBy(() -> this.decoder.decode(token));
	}

	@Test
	@DisplayName("LP-4 TC-2.3 W-10 A token whose audience is only account is rejected")
	void otherAudienceIsRejected() {
		String token = TestTokens.sign(TestTokens.validClaims("ASSESSOR").audience(List.of("account")));

		assertThatExceptionOfType(JwtValidationException.class).isThrownBy(() -> this.decoder.decode(token));
	}

	@Test
	@DisplayName("LP-4 TC-2.4 W-11 A token that expired 30 seconds before the clock is accepted (60 seconds' allowance)")
	void expiredWithinAllowanceIsAccepted() {
		Instant expiry = Instant.parse("2026-12-21T23:59:30Z");
		String token = TestTokens.sign(TestTokens.claimsExpiringAt(expiry, "ASSESSOR"));

		Jwt jwt = this.decoder.decode(token);

		assertThat(jwt.getExpiresAt()).isEqualTo(expiry);
		assertThat(jwt.getIssuer()).hasToString(TestTokens.ISSUER);
		assertThat(jwt.getAudience()).containsExactly("loan-portal");
	}

	@Test
	@DisplayName("LP-4 TC-2.5 W-12 A token that expired 61 seconds before the clock is rejected")
	void expiredBeyondAllowanceIsRejected() {
		String token = TestTokens
			.sign(TestTokens.claimsExpiringAt(Instant.parse("2026-12-21T23:58:59Z"), "ASSESSOR"));

		assertThatExceptionOfType(JwtValidationException.class).isThrownBy(() -> this.decoder.decode(token));
	}

	@Test
	@DisplayName("LP-4 TC-2.6 A token not valid until 61 seconds after the clock is rejected")
	void notYetValidBeyondAllowanceIsRejected() {
		String token = TestTokens.sign(TestTokens.validClaims("ASSESSOR")
			.notBeforeTime(Date.from(Instant.parse("2026-12-22T00:01:01Z")))
			.expirationTime(Date.from(Instant.parse("2026-12-22T00:06:01Z"))));

		assertThatExceptionOfType(JwtValidationException.class).isThrownBy(() -> this.decoder.decode(token));
	}

	@Test
	@DisplayName("LP-4 TC-2.9 A token whose typ header is secevent+jwt is rejected")
	void otherTypeIsRejected() {
		String token = TestTokens.sign(TestTokens.validClaims("ASSESSOR"), new JOSEObjectType("secevent+jwt"));

		assertThatExceptionOfType(BadJwtException.class).isThrownBy(() -> this.decoder.decode(token));
	}

	@Test
	@DisplayName("LP-4 TC-2.10 A token without exp is rejected")
	void missingExpiryIsRejected() {
		JWTClaimsSet.Builder claims = TestTokens.validClaims("ASSESSOR").expirationTime(null);
		assertThat(claims.build().getExpirationTime()).as("the test token has no exp").isNull();
		String token = TestTokens.sign(claims);

		assertThatExceptionOfType(BadJwtException.class).isThrownBy(() -> this.decoder.decode(token));
	}

	// ---- Roles from the token (AC-10) ----

	@Test
	@DisplayName("LP-4 TC-10.1 W-13 Of offline_access, ASSESSOR and uma_authorization, only ROLE_ASSESSOR is an authority")
	void otherRealmRolesAreIgnored() {
		Jwt jwt = jwt(Map.of("realm_access",
				Map.of("roles", List.of("offline_access", "ASSESSOR", "uma_authorization"))));

		Collection<GrantedAuthority> authorities = SecurityConfiguration.realmRoles(jwt);

		assertThat(authorities).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_ASSESSOR");
	}

	@Test
	@DisplayName("LP-4 TC-10.2 A token without realm_access has no authorities")
	void noRealmAccessHasNoAuthorities() {
		Jwt jwt = jwt(Map.of("scope", "openid"));

		assertThat(SecurityConfiguration.realmRoles(jwt)).isEmpty();
	}

	private static Jwt jwt(Map<String, Object> claims) {
		return Jwt.withTokenValue("test-token")
			.header("alg", "RS256")
			.subject("test-user")
			.claims(c -> c.putAll(claims))
			.build();
	}

}
