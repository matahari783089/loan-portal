# LP-20 Serviceability, part 1, the applicant's financial details: code

Status: see [acceptance-criteria.md](acceptance-criteria.md).

## Tasks

Each small enough for one agent session, started with this spec and the task. Tests come before code.

- [x] 1. `api.yml`: the two operations and their schemas, the 413 answer on every operation with a body, and
  `containerDefaultToNull` in `pom.xml` (D-1, D-5, D-6, D-8, D-13); regenerate, and
  check that the existing generated lists behave as before.
- [x] 2. The failing web tests, against a compile skeleton: every case in [test-cases.md](test-cases.md) that isn't marked
  "not built". The others need the entities, so each is written, failing first, at the start of the task its row names.
- [x] 3. Migration `V4__financial_details.sql`, the entities and the repository (D-2, D-5). Tests TC-1.2, TC-2.2.
- [x] 4. The two access rules in `SecurityConfiguration`, before the endpoints because every other path is refused; LP-4's
  "Access" and "Roles" tables and its P-1 test (D-4). Test TC-18.1 passes with task 5.
- [x] 5. Mapper, `FinancialDetailsService` and controller (D-1, D-3, D-4, D-7); the two Jackson settings (D-9, D-12) and the
  text for a list that is too long (D-10). Tests TC-1.1 to TC-17.1, TC-19.1, TC-22.1, TC-22.2 and P-1 to P-3.
- [x] 6. Reinstating copies the details, with the notes in LP-2's AC-17 and D-8 (D-11). Tests TC-20.1, TC-21.1.
- [x] 7. The body size filter and its setting (D-13). Tests TC-23.1 to TC-23.4.
- [x] 8. README API table, Postman requests, `CHANGELOG.md`, and `docs/architecture.md` as the design's "Context and fit"
  says.

## Implementation notes

**Task 1 (29 Dec 2026).** `containerDefaultToNull` changes one existing class, `ActionOption`: its two lists now start as
`null`. `LoanApplicationMapperImpl` always sets both, from lists the workflow never leaves `null`, so by reading
the code the actions response is the same; `LoanApplicationMapperTest` and `LoanApplicationActionsControllerTest` check it
in the build. Until tasks 4 and 5, the new endpoints are in the contract but no controller implements them, which the
build doesn't report (ADR 0002, Caveats); `anyRequest().denyAll()` in `SecurityConfiguration` refuses them until then.

The generated classes' `toString()` prints every value, so a `FinancialDetails` object must never be logged (AC-19).

**Task 2 (29 Dec 2026).** The web tests mock the services, so TC-1.1, TC-1.3, TC-2.1, TC-3.1, TC-4.1, TC-16.1 and TC-17.1
show only the HTTP half so far: task 5 adds a service test under the same ID for the rule itself. They expect a list that
is too long to say "must have at most 20 entries", and a body that is too large to name "64 KB". `FinancialDetailsService`
is a skeleton that throws until task 5, and `FinancialDetailsNotFoundException` is complete.

The user's full run on 29 Dec 2026: 4,323 tests, 79 not passing, all in `FinancialDetailsControllerTest` (69),
`FinancialDetailsAccessTest` (1) and `RequestBodyLimitTest` (9), because the endpoints answer 403 and no filter or Jackson
setting refuses the rest. P-3 and TC-23.4 pass already: the contract and the access rules cover them. The existing actions
tests pass, which confirms task 1's note on `ActionOption`.

**Task 3 (29 Dec 2026).** `FinancialDetails` is the aggregate's root. A new recording calls `redeclare()`, which clears the
lists, then adds the entries again; for a first one, the constructor does the same job. The entities have their own copies
of the seven enums, mapped by name, so a new value goes in both places, as for `LoanStatus`. The user's full run: 4,325
tests, TC-1.2 and TC-2.2 pass on PostgreSQL, and only task 2's 79 don't pass.

**Tasks 4 and 5 (29 Dec 2026).** `JacksonConfiguration` holds D-9's setting. Web slice tests don't load `@Configuration`
classes, so a test that needs it imports it, as with `SecurityConfiguration`. Every `@WebMvcTest` that loads all controllers
now needs a mock of `FinancialDetailsService`. Tried in a running copy on H2 with sign-in opened: the answers for the first
recording, a replacement, a `null` entry, a fraction, a third decimal place, 21 entries, a missing list and an unknown
application are the spec's; 5 rounds of 8 first recordings at once gave one 201 each, otherwise 200 or 409 and never a 500;
the log held none of three declared values searched for. TC-19.1 searches for every amount, type and frequency, the region
and the employment, but not the household's numbers, 2 and 1, which any log line may hold. The user's full run: 4,351
tests, 5 not passing, all in `RequestBodyLimitTest` (TC-23.1 and TC-23.2), which wait for task 7. After it, TC-19.1 gained
three values and P-1 the smallest amount, 0.01.

**Tasks 6 and 7 (29 Dec 2026).** `LoanApplicationService` now needs a `FinancialDetailsService`, so a test that builds or
imports the first needs the second. `RequestBodyLimitFilter` isn't a bean: Spring Boot would also run it outside the security
chain, before the token and role checks. Tried in a running copy on H2, where every caller was a lending officer: 65,536 bytes
accepted and 65,537 refused, with and without a `Content-Length`; 1.4 MB and 20 MB refused in under 0.03 seconds, after
Tomcat had taken at most 0.5 MB from the client; reinstating copied the details, and changing the copy left the original's. The
user's full run: 4,353 tests, all passing. TC-20.1 was written
before the copy but not run without it, so it was never seen failing; without the copy, reading the new Draft's details
would be a 404.

**After the code review (29 Dec 2026).** Three defects fixed, INC-45 to INC-47:

- A form-encoded `PUT` got past the size limit (AC-23), because Spring Boot's `FormContentFilter` read all of it before the
  security chain. `spring.mvc.formcontent.filter.enabled=false` turns it off; TC-23.1 and TC-23.2 now send forms too.
  In the running copy, a 20 MB form `PUT` was sent in full before the fix, even with an invalid token. After it, the answer
  is a 413 (401 with the invalid token), with or without a `Content-Length`, after at most 0.5 MB.
- Two changes at the same clock time didn't raise the version, so D-3's check missed them (AC-6). `detailsRecorded()` always
  changes the time, by a microsecond when the clock hasn't moved.
- A read during a replacement could mix old and new figures (AC-14), because each of its queries saw the latest commit.
  `get` now reads one snapshot (`REPEATABLE_READ`).

Measured on H2 with two clients replacing one Draft's details for 12 seconds: 2,552 mixed answers in 55,571 reads before the
fixes, 1,342 in 46,335 with only the version fix, 179 in 46,671 with only the snapshot, and none in 48,163 with both.

A second review, of the fixes, led to three more changes: a last-changed time in the future (a clock that ran fast) is set back
to now by a recording (AC-5), the same-time test also checks what is stored, and `get`'s Javadoc warns callers that have their
own transaction. The user's full run with all of it: 4,362 tests, all passing.
