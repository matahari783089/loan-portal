package com.example.loanportal;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Tokens made by the tests, never by Keycloak (LP-4 test-cases.md): signed with an RSA key generated when the tests
 * start, never stored in a file, and checked by the application's own decoder, {@link SecurityConfiguration#decoder}
 * (D-2), given the test key and a clock fixed at {@link #NOW}.
 */
public final class TestTokens {

	/** The application's clock in the token-check tests (test-cases.md). */
	public static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

	public static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

	/** The configured issuer, the default of {@code loanportal.security.issuer} (D-2). */
	public static final String ISSUER = "http://localhost:8180/realms/loan-portal";

	/** The key the test decoder trusts. */
	public static final KeyPair KEY = newKeyPair();

	private TestTokens() {
	}

	/** A new RSA key pair, for the key the decoder trusts or for another one (TC-2.1). */
	public static KeyPair newKeyPair() {
		try {
			KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
			generator.initialize(2048);
			return generator.generateKeyPair();
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	/**
	 * The decoder the tests use: RS256 against the test key, with the application's checks (D-2), on {@link #CLOCK}.
	 */
	public static JwtDecoder decoder() {
		return SecurityConfiguration.decoder(NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY.getPublic())
			.signatureAlgorithm(SignatureAlgorithm.RS256)
			.build(), ISSUER, CLOCK);
	}

	/**
	 * Claims that pass every check (D-2): the issuer, {@code aud} {@code loan-portal}, issued at {@link #NOW} and
	 * valid for 5 minutes; with the roles in {@code realm_access.roles}, or without {@code realm_access} when none are
	 * given.
	 */
	public static JWTClaimsSet.Builder validClaims(String... realmRoles) {
		JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder().issuer(ISSUER)
			.audience(List.of("loan-portal"))
			.subject("test-user")
			.issueTime(Date.from(NOW))
			.expirationTime(Date.from(NOW.plusSeconds(300)));
		if (realmRoles.length > 0) {
			claims.claim("realm_access", Map.of("roles", Arrays.asList(realmRoles)));
		}
		return claims;
	}

	/** Valid claims that expire at the instant, issued 5 minutes before it. */
	public static JWTClaimsSet.Builder claimsExpiringAt(Instant expiry, String... realmRoles) {
		return validClaims(realmRoles).issueTime(Date.from(expiry.minusSeconds(300)))
			.expirationTime(Date.from(expiry));
	}

	/** The claims signed with RS256 by the key the decoder trusts. */
	public static String sign(JWTClaimsSet.Builder claims) {
		return sign(claims, KEY);
	}

	/** The claims signed with RS256 by the given key, with no {@code typ} header. */
	public static String sign(JWTClaimsSet.Builder claims, KeyPair key) {
		return sign(claims, key, null);
	}

	/** The claims signed with RS256 by the key the decoder trusts, with the {@code typ} header (TC-2.9). */
	public static String sign(JWTClaimsSet.Builder claims, JOSEObjectType type) {
		return sign(claims, KEY, type);
	}

	private static String sign(JWTClaimsSet.Builder claims, KeyPair key, JOSEObjectType type) {
		try {
			SignedJWT jwt = new SignedJWT(
					new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").type(type).build(), claims.build());
			jwt.sign(new RSASSASigner((RSAPrivateKey) key.getPrivate()));
			return jwt.serialize();
		}
		catch (JOSEException ex) {
			throw new IllegalStateException(ex);
		}
	}

}
