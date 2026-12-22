---
name: new-endpoint
description: Add a REST endpoint contract-first: spec, api.yml, generate, tests, code, README, Postman and CHANGELOG. Stops for approval of the spec; the user reviews the rest in the pull request and merges it.
argument-hint: "<LP-n> <METHOD> <path>, e.g. LP-2 GET /api/loanApplications/{id}/history"
disable-model-invocation: true
---

Add this endpoint to loan-portal, following `AGENTS.md`:

$ARGUMENTS

Stop at the end of any step that fails, and say why. Never edit generated code, never run Maven tests (ask the user
to run them in IntelliJ), and make Java edits through `scripts/edit.jsh`.

1. **Branch:** run `git branch --show-current`. If it is `main`, stop and ask for a branch.
2. **Spec:** find the endpoint in the item's spec (`docs/specs/LP-n-*/`). If no approved acceptance criterion covers
   it, follow the steps in `.claude/skills/spec/SKILL.md` (usually a behaviour change to an existing spec) and **stop
   for approval**. Once the user approves, commit the spec (see "Committing" below), push, and open the ticket's pull
   request, or add to the one already open for it today; then continue: the spec is committed before the code.
3. **Contract:** change `src/main/resources/api.yml` first: the path under the right tag, the response schema, an
   upper bound on every parameter, and the error responses as `ProblemDetail` (404 for an unknown ID, 400 for an
   invalid parameter). Run `mvnw.cmd generate-sources` and read the generated interface method it must implement.
4. **Tests first,** from the spec's test cases, each display name starting with its TC ID:
   - controller: `@WebMvcTest` with `@MockitoBean` for the status codes, the body and the problem details;
   - service: Mockito unit tests for the rules;
   - repository: `@DataJpaTest` against Testcontainers PostgreSQL for any new query.
   Ask the user to run them in IntelliJ and confirm they fail for the right reason.
5. **Code:** repository query, service method (it owns the transaction and the rules), mapper, and the controller
   method implementing the generated interface. The entity never leaves the service layer.
6. **Around it:** the README's API table, a request with tests in the matching `postman/` collection, and a
   `CHANGELOG.md` entry. Tick the tasks done in the spec's `code.md`.
7. **Check:** ask the user to run the tests in IntelliJ; then run `/check-rules uncommitted`, fix what it finds, and
   show its report. Commit (see "Committing"), push, and show the pull request in the browser pane with
   `git status --short` or its files. Don't merge: the pull request is the user's review point, and they say when to
   merge (CHG-23).

**Committing:** follow steps 1 to 4 of `.claude/skills/commit/SKILL.md` (never on `main`; `--intent-to-add` for new
files and no secrets; `/check-rules` on exactly this diff; an `LP-n:` message in a file), then stage, check the branch
again and run `git commit -F <file>`, without waiting for approval (CHG-23). Open a pull request with
`gh pr create --body-file <file>`, its title starting with the ticket, and never `-m` or `--body` (INC-12, INC-20).
