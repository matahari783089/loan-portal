package com.example.loanportal;

import java.time.Clock;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

/**
 * For {@code @WebMvcTest}s that import {@link SecurityConfiguration}: the application's {@link Clock}, fixed at
 * {@link TestTokens#NOW}, and a {@link JwtDecoder} that trusts the test key ({@link TestTokens#decoder()}). Both are
 * {@code @Primary}, so they win over the application's own beans of the same type wherever one is looked up by type,
 * as the resource server looks up its decoder. A {@code @WebMvcTest} has no {@code ClockConfiguration}, so this
 * {@link Clock} is also the one the application's own decoder bean gets there.
 * <p>
 * The decoder is built on its first use, so a context loads even before {@link SecurityConfiguration#tokenValidator}
 * exists (LP-4 task 2's skeleton).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestSecurityConfiguration {

	@Bean
	@Primary
	Clock testClock() {
		return TestTokens.CLOCK;
	}

	@Bean
	@Primary
	JwtDecoder testJwtDecoder() {
		return new JwtDecoder() {

			private JwtDecoder decoder;

			@Override
			public synchronized Jwt decode(String token) {
				if (this.decoder == null) {
					this.decoder = TestTokens.decoder();
				}
				return this.decoder.decode(token);
			}

		};
	}

}
