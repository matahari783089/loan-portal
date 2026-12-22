# 0006 Scheduled jobs with Spring's `@Scheduled`, written to be safe to rerun

**Status:** Accepted, 15 Dec 2026, with LP-2 task 2b (the expiry job, D-16).

## Context

LP-2 adds the first background job: once a day it expires Draft and Withdrawn applications nobody has changed for 30
days (AC-28). More are planned, such as the DocuSign reconciliation job that asks for the status of envelopes still
pending (`docs/learning-plan.md`). Each job reads due rows from PostgreSQL and changes them through the service, the
same way a user's action does.

The app runs as one container from `compose.yaml` ([architecture](../architecture.md), "Deployment"), and the core
stays one deployable ([ADR 0001](0001-modular-monolith.md)). The decision should still say when a lock or a
persistent scheduler becomes worth it.

## Options considered

Checked at the source on 15 Dec 2026 (`AGENTS.md`, CHG-14). Release dates are from the Maven Central directory
listings.

1. **Spring's `@Scheduled`**, switched on with `@EnableScheduling`: a cron expression from a property, run by a
   scheduler inside the application context. Part of Spring Framework, so no dependency and no tables. The
   [scheduling reference](https://docs.spring.io/spring-framework/reference/integration/scheduling.html) describes no
   clustering and no stored schedule. So each running instance runs its own copy of every job, and nothing records a
   run missed while the app is down.
2. **`@Scheduled` with ShedLock:** the same jobs, plus a lock row in the database; per its
   [README](https://github.com/lukas-krecan/ShedLock), only one task with the same name runs at a time, and the other
   nodes skip it. Each job gets `@SchedulerLock(name = …)`, the configuration `@EnableSchedulerLock`, and the app a
   `LockProvider` bean (for example `JdbcTemplateLockProvider`) and a `shedlock` table. The README lists version 7.x
   for Spring Boot 4.x on Java 17 or later; Apache-2.0. Maintained: `shedlock-spring` 7.12.0 was released on
   23 Nov 2026, 7.11.0 on 7 Nov 2026. The README says it is only a lock, not a full scheduler.
3. **Quartz** through `spring-boot-starter-quartz`, which Spring Boot 4.1 auto-configures
   ([reference](https://docs.spring.io/spring-boot/4.1/reference/io/quartz.html)), with a JDBC job store
   (`spring.quartz.job-store-type=jdbc`). Its documentation says that with the JDBC job store
   [clustered](https://www.quartz-scheduler.org/documentation/quartz-2.3.0/configuration/ConfigJDBCJobStoreClustering.html),
   only one node fires a job for each firing, and that on start the scheduler looks for persistent triggers that
   [misfired](https://www.quartz-scheduler.org/documentation/quartz-2.3.0/tutorials/tutorial-lesson-04.html) while it
   was shut down. Spring Boot 4.1's
   [dependency versions](https://docs.spring.io/spring-boot/4.1/appendix/dependency-versions/coordinates.html) list
   Quartz 2.5.2, released on 1 Dec 2025 (2.5.1 on 24 Oct 2025); the 2.5 line moved to the Jakarta namespace and JDK 11
   ([releases](https://github.com/quartz-scheduler/quartz/releases)); Apache-2.0
   ([repository](https://github.com/quartz-scheduler/quartz)). It adds its own tables, which here
   would come from a Flyway migration: Spring Boot can create them at startup (`spring.quartz.jdbc.initialize-schema`,
   for example `always`), but its reference warns that those scripts drop the existing tables, deleting all triggers,
   on every restart. Each job becomes a Quartz `Job` class with a trigger.

## Decision

Option 1, with every job written so it doesn't need what options 2 and 3 add:

- **Catch-up by query, not by misfire policy:** a job selects everything due at or before its cutoff, not what became
  due since the last run, so a missed run is made up by the next one. The expiry job selects applications last changed
  at or before now minus `loanportal.expiry.after`.
- **One transaction per row, checked again:** the job hands each ID to a service method that reads the row again in
  its own transaction and leaves it if it's no longer due. One failure is logged and the job carries on.
- **Safe to run twice at once:** if two runs reach the same row, the second either finds it already changed and
  leaves it, or fails on the `@Version` column (LP-2 D-5, tested by TC-21.1); either way it is logged, and no data is
  wrong.
- **Settings in properties:** each job's cron and thresholds are properties, such as `loanportal.expiry.cron` and
  `loanportal.expiry.after`; the cron runs in UTC (`zone = "UTC"`).
- **Time from the `Clock`**, so tests fix "now".

## Consequences

- No dependency and no extra tables; a job is a method with an annotation, and its logic is tested without a
  scheduler.
- A run missed while the app is down happens at the next scheduled time, up to a day late for a daily job. AC-28 allows
  that ("the next time the daily expiry job runs").
- On several instances, every instance would run each job: the data stays correct, but the work is repeated and some
  rows are logged as failed. **Revisit** when the app runs on more than one instance: add ShedLock (option 2) first;
  move to Quartz (option 3) only when jobs must be created or rescheduled at run time, need misfire handling beyond
  catch-up by query, or need their schedules kept in the database.
- In `@DataJpaTest` the test's transaction wraps the whole job run, so "one transaction per row" is checked only in the
  running app.

## Caveats

The top issues to watch, and what this project does about each:

- **Failures are quiet.** No run is stored, so the only record is the log, and nothing alerts anyone when a job fails
  every night. Spring Boot's `scheduledtasks` actuator endpoint shows each task's next run and its last run's time and
  status ([reference](https://docs.spring.io/spring-boot/4.1/api/rest/actuator/scheduledtasks.html)); this project
  has no actuator yet. Add it, with an alert on a failed run, with the observability work.
- **One thread for every job.** Spring Boot's scheduler "uses one thread by default"
  ([reference](https://docs.spring.io/spring-boot/4.1/reference/features/task-execution-and-scheduling.html)), so a
  slow job delays the others. Set `spring.task.scheduling.pool.size` when a second job is added.
- **Every instance runs every job.** Harmless for the data, as above, but repeated work: add ShedLock before running a
  second instance. ShedLock brings its own caveat: a lock held by an instance that dies stays until `lockAtMostFor`
  expires, so jobs pause until then, and its README says to set that "much longer than normal execution time".

Added 22 Dec 2026 (CHG-16):

- **The cron no longer runs in UTC.** The decision's "the cron runs in UTC" is superseded by
  [ADR 0007](0007-business-time-zone.md): every job's cron runs in the lender's time zone, `loanportal.time-zone`,
  so a job's time can fall in a daylight-saving change. The expiry job runs at 03:00 for that reason (LP-2 D-16).
