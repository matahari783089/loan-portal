package com.example.loanportal.audit.repository;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import com.example.loanportal.audit.entity.AuditEvent;
import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import org.springframework.data.repository.CrudRepository;
import org.springframework.data.repository.Repository;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * LP-4 TC-24.1 (AC-24, D-15): no code can update or delete an audit event, because the repository offers nothing but
 * {@code save} and the entity can't be changed. Plain JUnit, by reflection.
 */
class AuditEventRepositoryTest {

	@Test
	@DisplayName("LP-4 TC-24.1 AuditEventRepository declares only save and isn't a CrudRepository")
	void repositoryOnlySaves() {
		assertThat(Arrays.stream(AuditEventRepository.class.getMethods()).map(Method::getName))
			.as("every public method, inherited ones included")
			.containsExactly("save");
		assertThat(Arrays.stream(AuditEventRepository.class.getDeclaredMethods()).map(Method::getName))
			.containsExactly("save");
		assertThat(Repository.class).isAssignableFrom(AuditEventRepository.class);
		assertThat(CrudRepository.class.isAssignableFrom(AuditEventRepository.class)).isFalse();
	}

	@Test
	@DisplayName("LP-4 TC-24.1 AuditEvent has no setters and is @Immutable")
	void eventCantBeChanged() {
		assertThat(AuditEvent.class.isAnnotationPresent(Immutable.class)).isTrue();
		assertThat(Arrays.stream(AuditEvent.class.getDeclaredMethods())
			.filter(method -> !Modifier.isPrivate(method.getModifiers()))
			.map(Method::getName)).as("methods that could change an event")
			.noneMatch(name -> name.startsWith("set"));
	}

}
