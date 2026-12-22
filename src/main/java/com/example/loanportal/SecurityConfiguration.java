package com.example.loanportal;

import java.time.Clock;
import java.util.Collection;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call each endpoint (LP-4 D-1 to D-5, D-7, ADR 0008). Shared by every feature, so it sits in the root
 * package, like {@link ClockConfiguration}.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

	/** The audience every token must name (D-2). */
	static final String AUDIENCE = "loan-portal";

	/**
	 * Skeleton (LP-4 task 2): every request is let through, as before LP-4, so the existing tests keep passing. Task 4
	 * replaces it with the "Access" table, the token checks and the 401 and 403 problem details.
	 */
	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		return http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
				.build();
	}

	/**
	 * The checks every token must pass besides its signature: the issuer, the audience, and {@code exp} and
	 * {@code nbf} with 60 seconds' allowance on the application's clock (D-2). The app's decoder and the tests'
	 * decoder, which uses a test key, both use these validators.
	 */
	static OAuth2TokenValidator<Jwt> tokenValidator(String issuer, Clock clock) {
		throw new UnsupportedOperationException("LP-4 task 4: SecurityConfiguration.tokenValidator");
	}

	/** The token's realm roles among the four, as authorities; any other role is ignored (D-3). */
	static Collection<GrantedAuthority> realmRoles(Jwt jwt) {
		throw new UnsupportedOperationException("LP-4 task 4: SecurityConfiguration.realmRoles");
	}

}
