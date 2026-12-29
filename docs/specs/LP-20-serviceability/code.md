# LP-20 Serviceability, part 1, the applicant's financial details: code

Status: see [acceptance-criteria.md](acceptance-criteria.md).

## Tasks

Each small enough for one agent session, started with this spec and the task. Tests come before code.

- [x] 1. `api.yml`: the two operations and their schemas, the 413 answer on every operation with a body, and
  `containerDefaultToNull` in `pom.xml` (D-1, D-5, D-6, D-8, D-13); regenerate, and
  check that the existing generated lists behave as before.
- [ ] 2. Failing tests from [test-cases.md](test-cases.md), taking "not built" out of its headings as they are written.
- [ ] 3. Migration `V4__financial_details.sql`, the entities and the repository (D-2, D-5). Tests TC-1.2, TC-2.2.
- [ ] 4. The two access rules in `SecurityConfiguration`, before the endpoints because every other path is refused; LP-4's
  "Access" and "Roles" tables and its P-1 test (D-4). Test TC-18.1 passes with task 5.
- [ ] 5. Mapper, `FinancialDetailsService` and controller (D-1, D-3, D-4, D-7); the two Jackson settings (D-9, D-12) and the
  text for a list that is too long (D-10). Tests TC-1.1 to TC-17.1, TC-19.1, TC-22.1, TC-22.2 and P-1 to P-3.
- [ ] 6. Reinstating copies the details, with the notes in LP-2's AC-17 and D-8 (D-11). Tests TC-20.1, TC-21.1.
- [ ] 7. The body size filter and its setting (D-13). Tests TC-23.1 to TC-23.4.
- [ ] 8. README API table, Postman requests, `CHANGELOG.md`, and `docs/architecture.md` as the design's "Context and fit"
  says.

## Implementation notes

**Task 1 (29 Dec 2026).** `containerDefaultToNull` changes one existing class, `ActionOption`: its two lists now start as
`null`. `LoanApplicationMapperImpl` always sets both, from lists the workflow never leaves `null`, so by reading
the code the actions response is the same; `LoanApplicationMapperTest` and `LoanApplicationActionsControllerTest` check it
in the build. Until tasks 4 and 5, the new endpoints are in the contract but no controller implements them, which the
build doesn't report (ADR 0002, Caveats); `anyRequest().denyAll()` in `SecurityConfiguration` refuses them until then.

The generated classes' `toString()` prints every value, so a `FinancialDetails` object must never be logged (AC-19).
