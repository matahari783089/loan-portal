# 0007 Business dates in the lender's time zone; times in UTC

**Status:** Accepted, 22 Dec 2026, with LP-2 task 7 (D-20, INC-37). Supersedes one line of
[ADR 0006](0006-scheduled-jobs-with-spring.md)'s decision: its cron no longer runs in UTC.

## Context

The lender works in Sydney, which is UTC+11 in summer and UTC+10 in winter. Until now the application's `Clock` was
in UTC, so every date it took was a UTC date. Before 11:00 Sydney time in summer, a signature recorded and dated that
day was rejected as "in the future", and a contract sent then was dated the day before (INC-37). The expiry job ran at
02:00 UTC, which is 13:00 in Sydney in summer. Times themselves are not the problem: they are stored as `Instant`s
and returned in UTC, which every client can convert.

## Options considered

1. **Keep UTC for everything** and ask users to date their actions in UTC. Simple, but wrong for a business whose
   staff and borrowers sign, send and count days in Sydney time, and the bug in INC-37 stays.
2. **One business time zone, a setting, for dates; UTC for times.** The application's `Clock` carries the zone, so
   every date taken from it is a Sydney date, while instants, which don't depend on a clock's zone, stay UTC.
3. **A time zone per customer, broker or branch.** Needed only if the lender works across zones; more data and more
   rules for every date, and out of scope for LP-2.

## Decision

Option 2. One setting, `loanportal.time-zone` (default `Australia/Sydney`), bound at startup as a `ZoneId` through
`@ConfigurationProperties`, so an unknown zone stops the app with an error naming the setting (LP-2 AC-39). It is the
zone of the application's `Clock`, and so of today's date and of event dates such as the contract sent (AC-38), and
the zone of every scheduled job's cron (`zone = "${loanportal.time-zone}"`). Times are stored as `Instant`s and
returned in UTC, as before. The JVM's default zone is not the business zone: it is pinned to UTC, in `main()` and in
the tests' JVM (Surefire's `argLine`), so the app behaves the same on every machine, and a test fails if production
code reads the time or the zone without the `Clock` (LP-2 TC-38.4, TC-38.5).

## Consequences

- A date means the same day to the lender's staff and to the system, at any hour.
- Code that needs a date takes it from the `Clock` (`LocalDate.now(clock)`, `LocalDate.ofInstant(instant,
  clock.getZone())`), never from the JVM's default zone, which the server's host decides.
- A cron's local time can fall in a daylight-saving change, so each job picks a time that exists once every day.
- Moving to option 3 later means storing a zone with the customer or branch and passing it wherever a date is taken.

## Caveats

- **Daylight saving skips and repeats an hour.** On the night Sydney's clocks go forward, 02:00 to 02:59 doesn't
  exist; on the night they go back, it comes twice. Spring's `CronExpression` (7.0.10) then skips a 02:00 job (3 Oct
  2027) or runs it twice (4 Apr 2027); at 03:00 it runs once each night. This was checked on 22 Dec 2026 by calling
  `CronExpression.next` in jshell across both nights (LP-2 D-16), so the expiry job runs at 03:00. Check any new
  job's time the same way.
- **A date taken without the `Clock` uses the JVM's default zone, UTC.** That is INC-37 again. TC-38.4 catches the
  common calls (`now()` without a clock, the default zone) by searching the source, but not every form, such as a
  date formatted without a zone. TC-38.5 fails if a test JVM starts without `-Duser.timezone=UTC` on a machine
  whose own zone isn't UTC, for example an IDE run configuration that ignores Surefire's `argLine` (LP-2 task 7
  notes); on a UTC machine, such as CI, it passes either way.
- **Nothing tests the app's own pin.** `main()` sets the JVM's default zone to UTC, but the tests never call
  `main()`, so TC-38.5 covers only the test JVM (LP-2 D-20). A start that bypasses `main()` would run in the host's
  zone.
- **One zone for the whole lender.** A branch or customer in another state, such as Perth (UTC+8), would see
  Sydney's dates; a zone per customer is out of LP-2's scope
  ([acceptance criteria](../specs/LP-2-assessment-workflow/acceptance-criteria.md), "Out of scope").
