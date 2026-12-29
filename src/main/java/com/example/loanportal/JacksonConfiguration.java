package com.example.loanportal;

import com.fasterxml.jackson.annotation.Nulls;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * How request bodies are read, besides the {@code spring.jackson} settings in {@code application.properties}. A web
 * slice test that needs it imports it, because slices don't load {@code @Configuration} classes.
 */
@Configuration(proxyBeanMethods = false)
public class JacksonConfiguration {

	/**
	 * Refuses a {@code null} entry in a list, such as {@code "incomes": [null]}, while the body is read. The generated
	 * {@code List<@Valid Income>} accepts one, which would end as a 500 (LP-20 D-9).
	 */
	@Bean
	JsonMapperBuilderCustomizer refuseNullListEntries() {
		return builder -> builder.changeDefaultNullHandling(handling -> handling.withContentNulls(Nulls.FAIL));
	}

}
