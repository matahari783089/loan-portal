package com.example.loanportal;

import java.util.TimeZone;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class LoanPortalApplication {

	/**
	 * Starts the app with the JVM's default zone set to UTC, whatever the host's zone, so the app behaves the same on
	 * every machine; business dates take the lender's zone from the {@code Clock} instead (LP-2 D-20, ADR 0007).
	 */
	public static void main(String[] args) {
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
		SpringApplication.run(LoanPortalApplication.class, args);
	}

}
