// Reports how much time was spent working with Claude Code on this project, per day, from the timestamps in its
// session transcripts (~/.claude/projects/*/*.jsonl). Only timestamps are read; message contents are not.
//
// Every transcript that mentions the project folder name is included, whichever tool wrote it (the desktop app or
// IntelliJ). Sessions running at the same time are merged, so overlapping time counts once. A gap with no activity
// longer than the idle limit counts as a break. Reading, reviewing or thinking without messaging Claude isn't visible,
// so real time is somewhat higher than "active".
//
// Usage (all properties optional):
//   jshell -q scripts/session-time.jsh                                    today
//   jshell -q -R-Dfrom=2026-12-10 -R-Dto=2026-12-14 scripts/session-time.jsh  a range of days
// Properties: from (default today), to (default: from), idle in minutes (10), planned minutes a day (180), and match,
// the text a transcript must contain to count (loan-portal).

import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.regex.*;

LocalDate today = LocalDate.now();
LocalDate from = LocalDate.parse(System.getProperty("from", today.toString()));
LocalDate to = LocalDate.parse(System.getProperty("to", from.toString()));
long idleSeconds = Long.parseLong(System.getProperty("idle", "10")) * 60;
long plannedMinutes = Long.parseLong(System.getProperty("planned", "180"));
String match = System.getProperty("match", "loan-portal");
ZoneId zone = ZoneId.systemDefault();
Pattern timestamp = Pattern.compile("\"timestamp\":\"([0-9T:.\\-]+Z)\"");

TreeSet<Instant> instants = new TreeSet<>();
Path projects = Path.of(System.getProperty("user.home"), ".claude", "projects");
try (var files = Files.walk(projects, 2)) {
    for (Path file : files.filter(p -> p.toString().endsWith(".jsonl")).toList()) {
        List<String> lines = Files.readAllLines(file);
        if (lines.stream().noneMatch(l -> l.contains(match))) continue;
        for (String line : lines) {
            Matcher m = timestamp.matcher(line);
            if (m.find()) {
                Instant instant = Instant.parse(m.group(1));
                LocalDate day = instant.atZone(zone).toLocalDate();
                if (!day.isBefore(from) && !day.isAfter(to)) instants.add(instant);
            }
        }
    }
}

Map<LocalDate, List<Instant>> byDay = new TreeMap<>();
for (Instant instant : instants) byDay.computeIfAbsent(instant.atZone(zone).toLocalDate(), d -> new ArrayList<>()).add(instant);

System.out.printf("Time zone %s; breaks are gaps over %d min; planned %d min a day%n", zone, idleSeconds / 60, plannedMinutes);
System.out.println("| Day | First to last activity | Span | Active | Active vs planned |");
System.out.println("|---|---|---|---|---|");
for (var entry : byDay.entrySet()) {
    List<Instant> day = entry.getValue();
    long active = 0;
    for (int i = 1; i < day.size(); i++) {
        long gap = Duration.between(day.get(i - 1), day.get(i)).toSeconds();
        if (gap <= idleSeconds) active += gap;
    }
    LocalTime first = day.get(0).atZone(zone).toLocalTime().withSecond(0).withNano(0);
    LocalTime last = day.get(day.size() - 1).atZone(zone).toLocalTime().withSecond(0).withNano(0);
    long span = Duration.between(day.get(0), day.get(day.size() - 1)).toMinutes();
    long activeMinutes = active / 60;
    System.out.printf("| %s | %s-%s | %d h %02d min | %d h %02d min | %+d%% |%n", entry.getKey(), first, last,
            span / 60, span % 60, activeMinutes / 60, activeMinutes % 60,
            Math.round(100.0 * (activeMinutes - plannedMinutes) / plannedMinutes));
}
if (byDay.isEmpty()) System.out.println("No activity found between " + from + " and " + to + ".");

/exit
