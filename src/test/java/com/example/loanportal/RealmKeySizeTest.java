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
 * LP-4 TC-13.1 (AC-13, D-10): the realm file's RS256 key provider makes keys of at least
 * {@code loanportal.security.min-key-length} bits, so raising the setting fails this test, on every build, until the
 * realm file is changed too. Plain JUnit: the setting is read from {@code application.properties} and the realm file
 * from {@code keycloak/loan-portal-realm.json}, relative to the project root, where Maven runs the tests. Keycloak's
 * export writes each component's config values as lists of strings, such as {@code "keySize": ["2048"]}.
 */
class RealmKeySizeTest {

	private static final Path PROPERTIES = Path.of("src/main/resources/application.properties");

	private static final Path REALM = Path.of("keycloak/loan-portal-realm.json");

	private static final String SETTING = "loanportal.security.min-key-length";

	private static final String KEY_PROVIDER = "org.keycloak.keys.KeyProvider";

	@Test
	@DisplayName("TC-13.1 The realm file's RS256 key provider has a keySize of at least loanportal.security.min-key-length")
	void realmKeySizeIsAtLeastTheMinimum() throws IOException {
		int minimum = minKeyLength();
		JsonNode provider = rs256Provider();

		JsonNode keySize = provider.path("config").path("keySize");
		if (!keySize.isArray() || keySize.size() != 1 || !keySize.get(0).isString()) {
			fail("The RS256 key provider in " + REALM + " has no keySize of one string, such as [\"2048\"]: " + keySize);
		}
		int bits = parse(keySize.get(0).asString(), "keySize of the RS256 key provider in " + REALM);

		assertThat(bits).as("keySize of the RS256 key provider in %s, against %s", REALM, SETTING)
			.isGreaterThanOrEqualTo(minimum);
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

	/** The one key provider with providerId rsa-generated and algorithm RS256; none, or more than one, fails. */
	private static JsonNode rs256Provider() throws IOException {
		JsonNode realm = JsonMapper.builder().build().readTree(Files.readString(REALM));
		JsonNode providers = realm.path("components").path(KEY_PROVIDER);
		if (!providers.isArray()) {
			fail(REALM + " has no components." + KEY_PROVIDER + " list");
		}
		List<JsonNode> rs256 = new ArrayList<>();
		for (JsonNode provider : providers) {
			JsonNode algorithm = provider.path("config").path("algorithm");
			boolean isRs256 = algorithm.isArray() && algorithm.size() == 1 && "RS256".equals(algorithm.get(0).asString());
			if ("rsa-generated".equals(provider.path("providerId").asString()) && isRs256) {
				rs256.add(provider);
			}
		}
		if (rs256.size() != 1) {
			fail(REALM + " should have exactly one " + KEY_PROVIDER + " with providerId rsa-generated and algorithm"
					+ " RS256, but has " + rs256.size());
		}
		return rs256.getFirst();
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
