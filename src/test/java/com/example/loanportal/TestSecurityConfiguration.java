package com.example.loanportal;

import java.time.Clock;

import com.example.loanportal.audit.repository.AuditEventRepository;
import com.example.loanportal.audit.service.AuditLog;
import org.mockito.Mockito;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;

/**
 * For {@code @WebMvcTest}s that import {@link SecurityConfiguration}: the application's {@link Clock}, fixed at
 * {@link TestTokens#NOW}, and a {@link JwtDecoder} that trusts the test key ({@link TestTokens#decoder()}). Both are
 * {@code @Primary}, so they win over the application's own beans of the same type wherever one is looked up by type,
 * as the resource server looks up its decoder. A {@code @WebMvcTest} has no {@code ClockConfiguration}, so this
 * {@link Clock} is also the one the application's own decoder bean gets there.
 *
 * <p>Since LP-4 part 2 the filter chain and {@code ApiExceptionHandler} record refusals through {@link AuditLog}
 * (D-17), so every web slice gets the real {@link AuditLog} and {@link CurrentUser}, writing to a mock
 * {@link AuditEventRepository} that stores nothing, in no-op transactions. A test that checks the events replaces one of them with its own
 * {@code @MockitoBean}.
 */
@TestConfiguration(proxyBeanMethods = false)
@Import({ AuditLog.class, CurrentUser.class })
public class TestSecurityConfiguration {

	@Bean
	AuditEventRepository auditEventRepository() {
		return Mockito.mock(AuditEventRepository.class);
	}

	/**
	 * A web slice has no database, so no transaction manager; {@link AuditLog} needs one for its refusals' new
	 * transactions (D-17). This one does nothing: begin, commit and rollback are no-ops.
	 */
	@Bean
	PlatformTransactionManager noOpTransactionManager() {
		return new AbstractPlatformTransactionManager() {

			@Override
			protected Object doGetTransaction() {
				return new Object();
			}

			@Override
			protected void doBegin(Object transaction, TransactionDefinition definition) {
			}

			@Override
			protected void doCommit(DefaultTransactionStatus status) {
			}

			@Override
			protected void doRollback(DefaultTransactionStatus status) {
			}

		};
	}

	@Bean
	@Primary
	Clock testClock() {
		return TestTokens.CLOCK;
	}

	@Bean
	@Primary
	JwtDecoder testJwtDecoder() {
		return TestTokens.decoder();
	}

}
