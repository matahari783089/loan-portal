package com.example.loanportal;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

/**
 * LP-4 TC-13.1 (AC-13, D-10): every RSA signing key provider in the realm file has a {@code keySize} of at least
 * {@code loanportal.security.min-key-length} bits, so raising the setting fails this test, on every build, until the
 * realm file is changed too. An RSA signing provider is one whose providerId is {@code rsa-generated}, {@code rsa},
 * {@code java-keystore} or another starting with {@code rsa}, except the encryption providers: a providerId starting
 * with {@code rsa-enc} ({@code rsa-enc-generated}, {@code rsa-enc}) or a {@code keyUse} of {@code ENC}. No RSA
 * signing provider fails, and so does one without a readable {@code keySize}, such as an imported {@code rsa} or
 * {@code java-keystore} key whose size isn't in the file. Plain JUnit: the setting is read from
 * {@code application.properties} and the realm file from {@code keycloak/loan-portal-realm.json}, relative to the
 * project root, where Maven runs the tests. Keycloak's export writes each component's config values as lists of
 * strings, such as {@code "keySize": ["2048"]}.
 */
class RealmKeySizeTest {

	private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");

	private static final Path REALM = Path.of("keycloak/loan-portal-realm.json");

	private static final String SETTING = "loanportal.security.min-key-length";

	private static final String KEY_PROVIDER = "org.keycloak.keys.KeyProvider";

	@Test
	@DisplayName("LP-4 TC-13.1 Every RSA signing key provider in the realm file has a keySize of at least loanportal.security.min-key-length")
	void realmKeySizeIsAtLeastTheMinimum() throws IOException {
		int minimum = minKeyLength();

		for (JsonNode provider : rsaSigningProviders()) {
			String name = describe(provider);
			JsonNode keySize = provider.path("config").path("keySize");
			if (!keySize.isArray() || keySize.size() != 1 || !keySize.get(0).isString()) {
				fail("The RSA signing key provider " + name + " in " + REALM + " has no keySize of one string, such as"
						+ " [\"2048\"], so its key size can't be checked against " + SETTING + ": " + keySize);
			}
			int bits = parse(keySize.get(0).asString().trim(),
					"keySize of the RSA signing key provider " + name + " in " + REALM);

			assertThat(bits).as("keySize of the RSA signing key provider %s in %s, against %s", name, REALM, SETTING)
				.isGreaterThanOrEqualTo(minimum);
		}
	}

	/** The setting from application.properties; a missing or non-numeric value fails the test. */
	private static int minKeyLength() throws IOException {
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(PROPERTIES)) {
			properties.load(reader);
		}
		String value = properties.getProperty(SETTING);
		if (value == null || value.isBlank()) {
			fail(SETTING + " is not set in " + PROPERTIES);
		}
		return parse(value.trim(), SETTING + " in " + PROPERTIES);
	}

	/** Every RSA signing key provider in the realm file; none fails. */
	private static List<JsonNode> rsaSigningProviders() throws IOException {
		JsonNode realm = JsonMapper.builder().build().readTree(Files.readString(REALM));
		JsonNode providers = realm.path("components").path(KEY_PROVIDER);
		if (!providers.isArray()) {
			fail(REALM + " has no components." + KEY_PROVIDER + " list");
		}
		List<JsonNode> rsa = new ArrayList<>();
		for (JsonNode provider : providers) {
			if (isRsaSigning(provider)) {
				rsa.add(provider);
			}
		}
		if (rsa.isEmpty()) {
			fail(REALM + " has no RSA signing " + KEY_PROVIDER + " (providerId rsa-generated, rsa, java-keystore or"
					+ " another starting with rsa, not rsa-enc, and keyUse not ENC), so no key size is checked");
		}
		return rsa;
	}

	/**
	 * An RSA provider (providerId starting with rsa, or java-keystore) that isn't an encryption one (providerId
	 * starting with rsa-enc, or keyUse ENC). A keyUse that is absent counts as signing.
	 */
	private static boolean isRsaSigning(JsonNode provider) {
		String providerId = string(provider.path("providerId"));
		boolean rsa = providerId.startsWith("rsa") || "java-keystore".equals(providerId);
		JsonNode keyUse = provider.path("config").path("keyUse");
		boolean encryption = providerId.startsWith("rsa-enc")
				|| (keyUse.isArray() && keyUse.size() == 1 && "ENC".equalsIgnoreCase(string(keyUse.get(0))));
		return rsa && !encryption;
	}

	/** The provider's name and providerId, for a failure message. */
	private static String describe(JsonNode provider) {
		return "\"" + string(provider.path("name")) + "\" (providerId " + string(provider.path("providerId")) + ")";
	}

	/** A string node's text; anything else, missing included, is the empty string. */
	private static String string(JsonNode node) {
		return node.isString() ? node.asString() : "";
	}

	private static int parse(String value, String what) {
		try {
			return Integer.parseInt(value);
		}
		catch (NumberFormatException ex) {
			return fail(what + " is not a whole number of bits: " + value);
		}
	}

}
