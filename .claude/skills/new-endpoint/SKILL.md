---
name: new-endpoint
description: Add a REST endpoint, or change one (such as a new parameter), contract-first: spec, api.yml, generate, a compile skeleton, tests, code, README, Postman and CHANGELOG. Stops for approval of the spec; the user reviews the rest in the pull request and merges it.
argument-hint: "<LP-n> <METHOD> <path>, e.g. LP-2 GET /api/loanApplications/{id}/history or LP-2 GET /api/loanApplications?status={status}"
disable-model-invocation: true
---

Add this endpoint to loan-portal, or make this change to an existing one, following `AGENTS.md`:

$ARGUMENTS

Stop at the end of any step that fails, and say why. Never edit generated code, never run Maven tests (ask the user
to run them in IntelliJ), and make Java edits through `scripts/edit.jsh`. `mvnw.cmd generate-sources` and
`mvnw.cmd test-compile` are fine to run.

1. **Branch:** run `git branch --show-current`. If it is `main`, stop and ask for a branch.
2. **Spec:** find the endpoint in the item's spec (`docs/specs/LP-n-*/`). If no approved acceptance criterion covers
   it, follow the steps in `.claude/skills/spec/SKILL.md` and **stop for approval**. A change to an existing endpoint,
   such as a new parameter, is a behaviour change to its spec; say so, and say what existing callers will see
   differently. Once the user approves, commit the spec (see "Committing" below), push, and open the ticket's pull
   request, or add to the one already open for it today; then continue: the spec is committed before the code. If the
   user changes a decision later, update the spec and commit it again before the code that follows it.
3. **Contract:** change `src/main/resources/api.yml` first: the path under the right tag, the response schema, an
   upper bound on every parameter (an enum is its own bound), and the error responses as `ProblemDetail` (404 for an
   unknown ID, 400 for an invalid parameter). A list's summary says its order. Run `mvnw.cmd generate-sources` and
   read the generated interface method it must implement.
4. **Compile skeleton:** make the code compile against the regenerated interface without the new behaviour, so the
   tests in step 5 can fail for the right reason rather than not compile. Changing an existing method's signature
   breaks the controller that implements it, and the tests need the service and repository methods they call. Give
   each its final signature and the least body that compiles: the controller passes the new values on, the service
   ignores them and does what it did before (or throws `UnsupportedOperationException` if it is new). Before adding a
   repository method, look for one that can serve with a different argument, and reuse it; a new or changed query
   starts as a `default` method that throws `UnsupportedOperationException`, so its test fails first too. Run
   `mvnw.cmd test-compile`.
5. **Tests first,** from the spec's test cases, each display name starting with its feature and TC ID (`LP-4 TC-14.1 …`):
   - controller: `@WebMvcTest` with `@MockitoBean` for the status codes, the body and the problem details;
   - service: Mockito unit tests for the rules;
   - repository: `@DataJpaTest` against Testcontainers PostgreSQL for any new or changed query.
   Before asking the user to run them in IntelliJ, list which tests should fail and which should already pass, and
   why: a controller that only passes a value on, a reused query, and a 400 that Spring already gives pass at once.
   Confirm the failures are exactly the expected ones, for the right reason; a test that passes
   when you expected a failure, or fails for another reason, is a finding to report before writing code.
6. **Code:** the repository query, the service method (it owns the transaction and the rules), the mapper, and the
   rest of the controller.
   The entity never leaves the service layer. Name constants after exactly what they hold (`NON_EXPIRED_STATUSES`,
   not `LISTED`). Run `mvnw.cmd test-compile`.
7. **Around it:** the README's API table, a request with tests in the matching `postman/` collection (its name cites
   the ACs it checks, or a TC only if that TC is an HTTP test with the same data), and a `CHANGELOG.md` entry that
   says what changed for existing callers. Tick the tasks done in the spec's `code.md`, with notes on what the first
   test run showed, and set the spec's status to Implemented for what is now done.
8. **Check:** ask the user to run all the tests in IntelliJ, and check from `target/surefire-reports` that the run
   is newer than the last code change; then run `/check-rules uncommitted`, fix what it finds, and show its report.
   Commit (see "Committing"), push, and show the pull request in the browser pane with `git status --short` or its
   files. Don't merge: the pull request is the user's review point, and they say when to merge (CHG-23).

**Committing:** follow steps 1 to 4 of `.claude/skills/commit/SKILL.md` (never on `main`; `--intent-to-add` for new
files and no secrets; `/check-rules` on exactly this diff; an `LP-n:` message in a file), then stage, check the branch
again and run `git commit -F <file>`, without waiting for approval (CHG-23). Open a pull request with
`gh pr create --body-file <file>`, its title starting with the ticket, and never `-m` or `--body` (INC-12, INC-20).
