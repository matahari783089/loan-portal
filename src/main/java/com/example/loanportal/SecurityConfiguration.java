package com.example.loanportal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.example.loanportal.audit.entity.AuditEventType;
import com.example.loanportal.audit.service.AuditLog;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.util.unit.DataSize;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Who may call each endpoint (LP-4 D-1 to D-5, D-7, ADR 0008). Shared by every feature, so it sits in the root
 * package, like {@link ClockConfiguration}. The action's own role, which depends on the request body, is checked in
 * the service (D-6).
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

	/** The audience every token must name (D-2). */
	static final String AUDIENCE = "loan-portal";

	/** The allowance on {@code exp} and {@code nbf} for clocks that differ a little (D-2). */
	static final Duration CLOCK_SKEW = Duration.ofSeconds(60);

	private static final String UNAUTHORIZED_DETAIL = "A valid bearer token is needed for this endpoint";

	private static final String FORBIDDEN_DETAIL = "Your role may not use this endpoint";

	/**
	 * The "Access" table of the LP-4 acceptance criteria, one rule per method and path; the repayment estimate is
	 * public, and every other request is denied (D-5). Bearer tokens only: no sessions, no cookies, so no CSRF (D-1).
	 */
	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, AuditLog auditLog, CurrentUser currentUser,
			@Value("${loanportal.max-request-body}") DataSize maxRequestBody) throws Exception {
		String[] everyRole = names(UserRole.values());
		String[] staff = names(UserRole.LENDING_OFFICER, UserRole.ASSESSOR, UserRole.MANAGER);
		String officer = UserRole.LENDING_OFFICER.name();
		JwtAuthenticationConverter roles = new JwtAuthenticationConverter();
		roles.setJwtGrantedAuthoritiesConverter(SecurityConfiguration::realmRoles);
		return http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(requests -> requests
						// A request that failed is forwarded to the error page, which must answer with the real status
						// (500), not a 403 or 401 from checking it again; /error itself stays denied (D-5).
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						.requestMatchers(HttpMethod.GET, "/api/repaymentEstimates").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/loanApplications", "/api/loanApplications/*",
								"/api/loanApplications/*/financialDetails")
						.hasAnyRole(everyRole)
						.requestMatchers(HttpMethod.POST, "/api/loanApplications").hasRole(officer)
						.requestMatchers(HttpMethod.PUT, "/api/loanApplications/*",
								"/api/loanApplications/*/financialDetails")
						.hasRole(officer)
						.requestMatchers(HttpMethod.GET, "/api/loanApplications/*/actions",
								"/api/loanApplications/*/history")
						.hasAnyRole(staff)
						.requestMatchers(HttpMethod.POST, "/api/loanApplications/*/actions").hasAnyRole(staff)
						.anyRequest().denyAll())
				// After the role check, so a caller without access still gets a 401 or 403, not a 413 (LP-20 D-13).
				.addFilterAfter(new RequestBodyLimitFilter(maxRequestBody), AuthorizationFilter.class)
				.oauth2ResourceServer(server -> server
						.jwt(jwt -> jwt.jwtAuthenticationConverter(roles))
						.authenticationEntryPoint(unauthorized(auditLog))
						.accessDeniedHandler(forbidden(auditLog, currentUser)))
				.exceptionHandling(exceptions -> exceptions
						.authenticationEntryPoint(unauthorized(auditLog))
						.accessDeniedHandler(forbidden(auditLog, currentUser)))
				.build();
	}

	/**
	 * The application's decoder: RS256 signatures checked against the realm's key set at
	 * {@code loanportal.security.jwk-set-uri}, through Spring Security's {@code withJwkSetUri}, which the docs say
	 * doesn't contact Keycloak at startup; LP-4 task 6 checks it in the running app (D-2).
	 */
	@Bean
	JwtDecoder jwtDecoder(@Value("${loanportal.security.issuer}") String issuer,
			@Value("${loanportal.security.jwk-set-uri}") String jwkSetUri, Clock clock) {
		return decoder(NimbusJwtDecoder.withJwkSetUri(jwkSetUri).jwsAlgorithm(SignatureAlgorithm.RS256).build(), issuer,
				clock);
	}

	/**
	 * A decoder that checks signatures against its keys, given the checks of {@link #tokenValidator}: the application
	 * passes one for the realm's key set and the tests one for a test key, so both check tokens the same way (D-2).
	 */
	static JwtDecoder decoder(NimbusJwtDecoder keys, String issuer, Clock clock) {
		keys.setJwtValidator(tokenValidator(issuer, clock));
		return keys;
	}

	/**
	 * The checks every token must pass besides its signature: the issuer, the audience, {@code exp} (required) and
	 * {@code nbf} with {@link #CLOCK_SKEW} allowance on the application's clock, and Spring's default checks, which
	 * {@code setJwtValidator} would otherwise drop: the {@code typ} header, and a certificate-bound token's thumbprint
	 * (D-2).
	 */
	static OAuth2TokenValidator<Jwt> tokenValidator(String issuer, Clock clock) {
		JwtTimestampValidator time = new JwtTimestampValidator(CLOCK_SKEW);
		time.setClock(clock);
		time.setAllowEmptyExpiryClaim(false);
		OAuth2TokenValidator<Jwt> audience = new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,
				aud -> aud != null && aud.contains(AUDIENCE));
		return JwtValidators.createDefaultWithValidators(List.of(time, new JwtIssuerValidator(issuer), audience));
	}

	/** The token's realm roles among the four, as authorities; any other role is ignored (D-3). */
	static Collection<GrantedAuthority> realmRoles(Jwt jwt) {
		Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
		if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
			return List.of();
		}
		Set<String> known = Arrays.stream(UserRole.values()).map(UserRole::name).collect(Collectors.toSet());
		return roles.stream()
			.filter(known::contains)
			.map(role -> UserRole.valueOf((String) role))
			.distinct()
			.<GrantedAuthority>map(role -> new SimpleGrantedAuthority(role.authority()))
			.toList();
	}

	/**
	 * No token, or one that was rejected: 401 (AC-1, AC-2, AC-12). {@code WWW-Authenticate} says {@code Bearer}, with
	 * {@code error="invalid_token"} for a rejected token and never a description, which could say why (D-7). A
	 * rejected token is recorded as a {@code TOKEN_REJECTED} audit event with the method and the path, and nothing
	 * from the token; a request with no token is not (LP-4 AC-21, AC-22, D-17).
	 */
	private static AuthenticationEntryPoint unauthorized(AuditLog auditLog) {
		return (request, response, exception) -> {
			if (rejectedToken(exception)) {
				auditLog.recordRefusal(AuditEventType.TOKEN_REJECTED, null, request.getMethod(), request.getRequestURI(),
						UNAUTHORIZED_DETAIL);
			}
			response.setHeader(HttpHeaders.WWW_AUTHENTICATE, rejectedToken(exception)
					? "Bearer error=\"invalid_token\"" : "Bearer");
			writeProblem(request, response, HttpStatus.UNAUTHORIZED, UNAUTHORIZED_DETAIL);
		};
	}

	private static boolean rejectedToken(AuthenticationException exception) {
		return exception instanceof OAuth2AuthenticationException;
	}

	/**
	 * A valid token whose roles may not use the endpoint: 403 (AC-4, AC-6, D-7), recorded as an {@code ACCESS_DENIED}
	 * audit event with the caller's username (LP-4 AC-20, D-17).
	 */
	private static AccessDeniedHandler forbidden(AuditLog auditLog, CurrentUser currentUser) {
		return (request, response, exception) -> {
			auditLog.recordRefusal(AuditEventType.ACCESS_DENIED, currentUser.username(), request.getMethod(),
					request.getRequestURI(), FORBIDDEN_DETAIL);
			writeProblem(request, response, HttpStatus.FORBIDDEN, FORBIDDEN_DETAIL);
		};
	}

	/**
	 * An RFC 9457 problem detail with fixed text, like the ones {@code ApiExceptionHandler} writes; nothing from the
	 * token is echoed (D-7). Written here because these answers are sent before any controller is reached.
	 */
	static void writeProblem(HttpServletRequest request, HttpServletResponse response, HttpStatus status,
			String detail) throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		response.getWriter().write("{\"type\":\"about:blank\",\"title\":\"" + status.getReasonPhrase()
				+ "\",\"status\":" + status.value() + ",\"detail\":\"" + detail + "\",\"instance\":\""
				+ jsonText(request.getRequestURI()) + "\"}");
	}

	private static String jsonText(String text) {
		StringBuilder escaped = new StringBuilder();
		for (char c : text.toCharArray()) {
			if (c == '"' || c == '\\') {
				escaped.append('\\').append(c);
			}
			else if (c < 0x20) {
				escaped.append(String.format("\\u%04x", (int) c));
			}
			else {
				escaped.append(c);
			}
		}
		return escaped.toString();
	}

	private static String[] names(UserRole... roles) {
		return Arrays.stream(roles).map(UserRole::name).toArray(String[]::new);
	}

}
