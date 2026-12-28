---
name: tests-from-acceptance-criteria
description: Use whenever tests are written, changed or reviewed for a feature that has a spec in docs/specs/LP-n-*/, and whenever an acceptance criterion, worked example, property or test case changes. Keeps the acceptance criteria, the test cases and the tests in step, with the spec leading, and stops for the user's approval before changing what they approve.
---

In loan-portal the acceptance criteria drive the tests: when an acceptance criterion changes, its test cases and tests
change with it, and the four spec files stay in step (`AGENTS.md`, "Specs and changes"). Follow these steps for the
feature's spec folder, `docs/specs/LP-n-*/`.

1. **Read the spec:** `acceptance-criteria.md` (`AC-n` and the status), `test-cases.md` (worked examples `W-n`,
   properties `P-n`, test cases `TC-n.m`), `design.md` (`D-n`) and `code.md` (tasks).
2. **Trace it:** run `jshell -q scripts/check-traceability.jsh` for missing and unknown IDs, find each test by the feature
   and ID that start its display name (`git grep -n "LP-2 TC-12.3" src/test`; P IDs the same way), and
   build a table: AC → its W-n, P-n and TC-n.m → the test class and method. Report every gap:
   - an AC with no test case, or a test case or property with no test;
   - a test whose ID isn't in `test-cases.md`, or that names a different AC;
   - a test whose inputs or expected result differ from its test case.
3. **The spec leads.** Change the spec first, then the tests, then the code; never the other way round.
   - When an AC changes, update the design items that name it, its worked examples, properties and test cases, then
     the tests, then the code.
   - When a test and its test case disagree, the test changes, unless the spec looks wrong: then stop and say why.
   - Never change an AC, a worked example, a property or an expected value to make a test pass (`AGENTS.md`).
4. **Stop for the user's approval** before changing an AC, a worked example, a property, or a test case's inputs or
   expected result: show the change as a diff, and say which ACs it follows from. Approval of the spec covers the
   test cases it lists. Without approval you may still fix a test to match its approved test case, add a test for an
   approved test case that has none, and update `code.md`'s tasks and notes.
5. **Write each test where its rule lives** (`AGENTS.md`, "Tests"): `@WebMvcTest` for what only HTTP shows (status
   codes, problem details, parameter conversion); Mockito service tests for rules; `@DataJpaTest` with Testcontainers
   PostgreSQL for queries; plain tests for mappers. Start each display name with its feature and
   TC or P ID (`LP-4 TC-14.1 …`), and take "not built" out of the spec's heading or row once the test is
   written. A property `P-n` is
   plain JUnit: every reachable case when they are finite, naming the shortest path to a failure; otherwise boundary
   values plus a few hundred inputs from a `Random` with a fixed seed. A regression test for a fix names the AC it
   protects.
6. **Failing first:** before the code, the tests must compile and fail for the right reason, against a compile
   skeleton if the code doesn't exist yet. Before asking the user to run them in IntelliJ, list which tests should
   fail and which should pass at once, and why; treat any other result as a finding. Never run Maven tests yourself.
7. **Report** the trace table from step 2 as it stands at the end, with what changed and what still waits for
   approval.
