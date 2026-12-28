package com.example.loanportal;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the rule that every date and time comes from the application's {@code Clock}, which carries the lender's
 * time zone, and never from the JVM's default zone, which the host decides (LP-2 D-20, ADR 0007, INC-37).
 */
class BusinessTimeZoneTest {

	/** A call that reads the time or the zone without the {@code Clock}. */
	private static final Pattern TIME_WITHOUT_THE_CLOCK = Pattern.compile(
			"\\b(Instant|LocalDate|LocalDateTime|LocalTime|ZonedDateTime|OffsetDateTime|Year|YearMonth)\\.now\\(\\s*\\)"
					+ "|\\bClock\\.systemDefaultZone\\(|\\bZoneId\\.systemDefault\\(|\\bTimeZone\\.getDefault\\(");

	@Test
	@DisplayName("LP-2 TC-38.4 No production code reads the time or the zone without the application's clock")
	void productionCodeTakesTimeOnlyFromTheClock() throws IOException {
		Path sources = Path.of("src/main/java");
		assertThat(sources).as("the production sources, from the project directory").isDirectory();
		List<String> found = new ArrayList<>();
		try (Stream<Path> files = Files.walk(sources)) {
			for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
				List<String> lines = Files.readAllLines(file);
				for (int i = 0; i < lines.size(); i++) {
					if (TIME_WITHOUT_THE_CLOCK.matcher(lines.get(i)).find()) {
						found.add(sources.relativize(file) + ":" + (i + 1) + ": " + lines.get(i).strip());
					}
				}
			}
		}
		assertThat(found).as("calls that bypass the Clock").isEmpty();
	}

	@Test
	@DisplayName("LP-2 TC-38.5 Tests run with the JVM's default zone in UTC, as on the server, whatever the machine's zone")
	void testsRunInUtc() {
		assertThat(ZoneId.systemDefault().normalized()).isEqualTo(ZoneId.of("UTC").normalized());
	}

}
