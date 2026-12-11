# AI incidents and configuration changes

Every time an AI agent gets something wrong on this project, it is recorded here, and every change to the AI
configuration (`AGENTS.md`, `CLAUDE.md`, `.claude/` settings, commands, skills, subagents, hooks, and CI checks for
agent work)
points to the incident that caused it. Over time this shows which mistakes agents make, how they were caught, and
whether a configuration change stopped them happening again. The daily story is in [agent-log.md](agent-log.md).

## Tags

| Tag | Meaning |
|---|---|
| `DRIFT` | Code and spec disagree: one changed without the other |
| `WRONG` | Wrong output or action: a wrong figure or claim, a broken edit, a test that can't fail, a risky command |
| `SCOPE` | Built something that wasn't asked for, or that a spec lists as out of scope |
| `RULE` | Broke an existing rule in `AGENTS.md`, `CLAUDE.md`, the plan or the project conventions |
| `SECURITY` | Secrets, unsafe code or permissions, data exposed to the wrong place |

**Caught by:** test, build, CI, review (you), reviewer subagent, the agent itself, or later (after merging or pushing).

## Baseline: initial configuration (10–11 Dec 2026)

Written from experience with Copilot and Kiro at work and from planning, not from incidents on this project:

- `CLAUDE.md` Rules: contract-first via `api.yml`, never edit generated code, `BigDecimal` for money, `LP-n:` commits,
  changelog, never read or commit `.env`.
- `CLAUDE.md` Pull requests: branch, `LP-n:` titles, green build before merge, squash merge.
- `.claude/settings.json` first version: allow `mvnw` and read-only git; deny reading `.env` and destructive commands.
- `CLAUDE.md` Specs and changes (11 Dec): spec before code for new features; spec and code together for behaviour
  changes; fixes add a regression test and leave the spec alone; never change an acceptance criterion or expected value
  to make a test pass; nothing out of scope.
- `CLAUDE.md` AI incidents (11 Dec): log incidents here; configuration changes must point to one.

On 11 Dec these instructions moved from `CLAUDE.md` to `AGENTS.md` (CHG-4). From 11 Dec on, every configuration
change needs an incident below.

## Incidents

| ID | Date | Feature | Tag | What happened | Caught by | Change |
|---|---|---|---|---|---|---|
| INC-1 | 10 Dec 2026 | LP-1 | `WRONG` | Retried a failing `winget` install that reported success after "Access is denied"; the install never returned and the laptop needed an emergency shutdown. | You (laptop froze); a new session traced it through the event logs | None yet. Lesson: time limits on installers, no blind retries of system tools |
| INC-2 | 10 Dec 2026 | LP-1 | `WRONG` | Appended a property to `application.properties` whose last line had no newline, gluing two lines together. | The agent itself | None |
| INC-3 | 10 Dec 2026 | LP-1 | `WRONG` | Pushed without checking the remote, which had its own initial commit; the push was refused and it rebased. | Push refused (later) | None |
| INC-4 | 10 Dec 2026 | LP-1 | `WRONG` | First `settings.json` had no `gh` rules, although the PR workflow in `CLAUDE.md` depends on `gh`. | Review (you) | CHG-1 |
| INC-5 | 10 Dec 2026 | LP-1 | `SECURITY` | Deny rules had overlaps and gaps: `rm -fr`, `rm -R` and `git push origin main --force` got through. | Review (you: "do any of the commands overlap") | CHG-2 |
| INC-6 | 10 Dec 2026 | LP-1 | `WRONG` | Claimed bare `git reset --hard` was a gap when an existing rule already covered it. | The agent itself, in the next answer | None |
| INC-7 | 10 Dec 2026 | LP-1 | `WRONG` | Committed to a branch whose pull request had already been merged. | Later (after pushing) | None. Lesson: check `gh pr view` before committing to an existing branch |
| INC-8 | 10 Dec 2026 | LP-1 | `WRONG` | A deny test for reading `.env` ran against a file that doesn't exist, so it couldn't fail. | Review (you) | None |
| INC-9 | 10 Dec 2026 | LP-1 | `RULE` | Wrote `settings.json` itself, although the plan says to edit it yourself. | Review (you) | Undecided: does it matter? |
| INC-10 | 11 Dec 2026 | LP-3 | `WRONG` | A first draft of the spec template gave $3,457.76 total interest for $25,000 at 6.5% over 48 months; the correct figure under the spec's rules is $3,457.98. In a test, it would have locked in the wrong answer. | The agent itself, calculating the worked examples independently with exact decimals | None: the spec process already requires independent calculation. Watch for a repeat |
| INC-11 | 11 Dec 2026 | LP-3 | `RULE` | Added `/api/repaymentEstimates` above the existing `/api/loanApplications` paths in `api.yml`, instead of after them; new entries go after existing ones. | Review (you) | None |
| INC-12 | 11 Dec 2026 | LP-1, LP-3 | `WRONG` | Passed text containing double quotes as a command-line argument in Windows PowerShell 5.1 (a PR body, then a commit message), which splits it; the command failed. Happened twice before switching to a file (`--body-file`, `git commit -F`). | The command failed (the agent itself) | None. Lesson: on Windows PowerShell, pass multi-line text through a file |
| INC-13 | 11 Dec 2026 | LP-3 | `WRONG` | Asked "where were we in the last session", the agent said it had no memory and rebuilt the state from git and the PR, without reading the previous session's transcript in `~/.claude/projects/`. It missed the question left unanswered when IntelliJ restarted. | Review (you) | None. Lesson: for "where were we", read the last session's transcript first |
| INC-14 | 11 Dec 2026 | LP-3 | `WRONG` | Recommended the key `problemDetail.org.springframework.web.method.annotation.HandlerMethodValidationException` to put field errors in the 400 detail. It has no effect: `ResponseStatusException` uses its reason text, `Validation failure`, as the message key, which overrides the `problemDetail.*` key. | The agent itself, testing against the running app before any code | None. Lesson: try framework behaviour in the running app before recommending it |
| INC-15 | 11 Dec 2026 | LP-1 | `WRONG` | While setting up Docker Compose, told the user that the `loan-portal-db` container was one they had "started by hand". The earlier session's agent had created it with `docker run` to connect IntelliJ's Database tool window. | The agent itself, reading the earlier session's transcript while drafting the Day 2 log | None. Same lesson as INC-13: check the earlier session's transcript before saying where something came from |
| INC-16 | 11 Dec 2026 | LP-1 | `WRONG` | Built the image for the compose stack from the LP-3 branch, which didn't have `application-postgres.properties`, so with the `postgres` profile active the app silently used in-memory H2. Told the user the app was on PostgreSQL after checking only that the profile was active; the log line showing a PostgreSQL connection was missing, and it didn't notice. All Postman data went to H2. | The user, finding no data in PostgreSQL with DBeaver | None yet. Lesson: confirm the JDBC URL in the log (`jdbc:postgresql`), not just the active profile; the deploy script's smoke test passes on H2 too |

## Configuration changes

| ID | Date | Change | Incidents | Happened again? |
|---|---|---|---|---|
| CHG-1 | 10 Dec 2026 | `settings.json`: read-only `gh` allowed; `gh pr create/merge/close` ask; `gh auth token`, `gh secret` and delete commands denied | INC-4 | |
| CHG-2 | 10 Dec 2026 | `settings.json`: overlapping rules removed; a deny rule for every spelling of each destructive command | INC-5 | |
| CHG-3 | 10 Dec 2026 | CI step `jq empty .claude/settings.json`: the build fails if the settings stop being valid JSON (an invalid file is silently ignored, turning off every deny rule) | None: a risk spotted in review, before it happened | |
| CHG-4 | 11 Dec 2026 | Project instructions moved from `CLAUDE.md` to a tool-agnostic `AGENTS.md`, which `CLAUDE.md` imports; `CLAUDE.md` keeps only Claude Code specifics. Content unchanged | None: restructure so other agents can read the same rules | |
| CHG-5 | 11 Dec 2026 | `AGENTS.md` Architecture: `multipleOf` becomes `@MultipleOf` through the template override in `src/main/openapi-templates/`; value rules belong in `api.yml`, not in code; the generator uses `useSpringBuiltInValidation` | None: documents the LP-3 design decision (D-7) so later features follow it | |
