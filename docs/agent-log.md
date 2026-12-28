# Agent log

One entry per day. This is your evidence for interviews: what you asked, what the agent got wrong, how you caught it.

```markdown
## Day N – <date> – <topic>
Goal / done when:
What I asked the agent to do:
What it got wrong (and how I caught it): (log each in ai-incident.md and give its INC-n ID here)
Prompt or command worth keeping:
Time: planned 3 h; active X h (from `scripts/session-time.jsh`, plus time reading or reviewing away from Claude);
what took the extra time, and whether it was planned.
Cost:
```

## Day 1 – Thu 10 Dec – Set up and first contact
Goal / done when: `CLAUDE.md` and `.claude/settings.json` are committed, and CI is green. Done: PR #3 squash-merged
into `main` as `db41c30` with the Build workflow green.

What I asked the agent to do:
- Morning, Claude Code in the desktop app:
  - Run `mvnw.cmd clean verify` and investigate a shutdown hang. A thread dump showed the cached test context
    running Hibernate's schema drop after Testcontainers had already stopped PostgreSQL; switching the repository
    test to `ddl-auto=create` cut the build from 48s to 22s.
  - Explain "open in view", then turn it off; review the build warnings and fix the ones that matter (Mockito loaded
    as a Java agent, OpenAPI generator defaults pinned).
  - Commit and push to GitHub, check CI, install `gh` and log in.
  - Explain the architecture and the contract-first flow. That led to a new backlog item, LP-16 API contract
    conformance.
  - Draft `CLAUDE.md` with `/init` and edit it myself (commits `bc88775` and `eacffcb`).
- Afternoon, Claude Code in the terminal:
  - Check why `.env.example` "returns nothing". It wasn't empty: it's tracked and lists eight variable names, and the
    blank output came from how the command was run.
  - Write `.claude/settings.json`: allow `mvnw` and read-only git, deny reading `.env` and destructive commands, test
    that a denied action is blocked, commit.
  - Follow-ups: add `gh` rules, remove overlapping rules and close gaps, explain why both Bash and PowerShell rules
    are needed, open the PR, add a CI check, merge, switch to `main`.

What it got wrong (and how I caught it):
- **Its `gh` install froze the laptop.** `winget source update` failed with "Access is denied" but reported
  success, and the follow-up install never returned; the laptop needed an emergency shutdown. Asked a new session to
  find out what happened: it read the previous transcript and the Windows event logs, traced the failure to
  security software holding winget's downloaded files, cleaned up, and installed
  `gh` from GitHub's MSI after checking its checksum and signature. Lesson: put a time limit on installers the agent
  runs, and don't let it retry a failing system tool blindly.
- **Garbled `application.properties`.** It appended `spring.jpa.open-in-view=false` to a file that already ended
  with that line and no newline, so the two got glued together. It noticed and rewrote the file. Lesson: check the
  diff of "one-line" edits too.
- **Pushed without checking the remote.** The commit hook rejected its first message and the push was refused,
  because GitHub had its own initial commit. It rebased onto it (changing the import commit's ID) and resolved a
  `README.md` conflict by keeping my version. Worth checking what's on the remote before the first push.
- **No `gh` rules in the first version**, although CLAUDE.md's PR workflow depends on `gh`. Caught by asking "is this
  file taking into account that we have gh". Fixed: read-only `gh` allowed, `gh pr create/merge/close` set to ask,
  `gh auth token`, `gh secret` and delete commands denied.
- **Redundant rules and gaps.** `./mvnw` and `./.env` were covered twice, while `rm -fr`, `rm -R` and
  `git push origin main --force` (flag after the branch) got through. Caught by asking "do any of the commands
  overlap". Lesson: the rules match command text, so every spelling of a command needs its own rule.
- **A wrong claim while explaining the gaps.** It listed `git reset --hard` with nothing after it as a gap, but the
  existing rule already covered it. It corrected itself in the next answer. Lesson: check its explanations, not only
  its code.
- **Committed to a branch whose PR was already merged.** The LP-1 work went onto `lp-16-contract-conformance-backlog`,
  whose PR #2 had been merged. Noticed only after pushing; fixed by opening PR #3. Lesson: check `gh pr view` before
  committing to an existing branch.
- **A deny test that couldn't fail.** The `.env` read test ran against a file that doesn't exist, so it proved little.
  The tests that counted used harmless commands that match a deny rule: `git clean -n`, `git restore --help`,
  `git push no-such-remote main --force`, `rm -fr` on a missing path.
- **It wrote `settings.json` itself**, although the plan says to edit it myself in IntelliJ. _TODO: decide whether
  that matters._

What I did wrong:
- **Pushed straight to `main`** (`f35a653`, a one-line edit to this log), breaking the CLAUDE.md rule that every
  change goes through a branch and a pull request. Nothing stopped it: the rule is only written down for the agent,
  and `main` has no branch protection yet. Day 15 adds that. Lesson: a rule that only the agent follows doesn't
  cover me; GitHub has to enforce it for both of us.

Prompt or command worth keeping:
- "do any of the commands overlap": a short question that made the agent audit its own work.
- "should we add unit tests for this": the answer was no, but it led to a CI step (`jq empty .claude/settings.json`)
  that fails the build if `settings.json` stops being valid JSON. An invalid file is silently ignored, which would turn
  off every deny rule.
- `! <command>` runs a command myself, outside the agent's permission rules. I used it for
  `git branch -D`, which the rules block for the agent.

Time / cost: _TODO_

## Day 2 – Fri 11 Dec – Plan mode and test-first (LP-3 repayment calculator)
Goal / done when: merged, with at least one agent mistake I caught written in the log. Done: PR #7 squash-merged into
`main` as `584e64a` with the Build workflow green; INC-11 is a mistake I caught. Not done: my line-by-line review, postponed to the next session (PR #7 was merged
before it).

What I asked the agent to do:
- Morning, Claude Desktop:
  - Asked whether `backlog.md` is a convention, and what Kiro calls it. Then set up spec-driven development the Kiro
    way, with Claude doing the work: each feature gets `docs/specs/LP-n-<name>/` with `acceptance-criteria.md`,
    `design.md`, `test-cases.md` and `code.md`, linked by IDs (AC-n, D-n, W-n, TC-n.m). That's close to the classic
    SDLC and gives a better control loop. The backlog stays, for the why in business language.
  - Discussed spec drift. I had thought keeping documentation current was the selling point of SDD; the agent called
    drift its main failure mode. Agreed rule: a behaviour change updates the spec and the code in the same PR, and a
    deliberate hand change to the code gets its spec change proposed as a diff for approval first.
  - Moved the project instructions into a tool-agnostic `AGENTS.md`, imported by `CLAUDE.md` (CHG-4). Added
    `docs/ai-incident.md` with five tags (`DRIFT`, `WRONG`, `SCOPE`, `RULE`, `SECURITY`), and the rule that every agent
    mistake gets a row.
  - Backlog: Artemis for messaging and microservices, since it's what I've worked with; DocuSign and valuations as
    separate services to show integration patterns; core banking (host) integration (LP-19); serviceability with
    living costs (LP-20); an Open Banking provider as a test fake behind an interface (LP-21); and verifying income
    and expenses from uploaded bank statements for Level 4. Asked whether to swap PostgreSQL for SQL Server; kept
    PostgreSQL and added SQL practice to the plan, since my SQL needs a refresh either way.
  - Kept interview stories in a private document outside the repository, and asked whether the AI configuration work
    could be a STAR story.
  - Committed it all as LP-1 (PR #6). Tried to review the PR inside the desktop app; signing in to GitHub there didn't
    work.
- Midday, Claude Code in IntelliJ:
  - Connect IntelliJ's Database tool window to PostgreSQL. There was nothing to connect to: the app runs on in-memory
    H2, and PostgreSQL only exists while the Testcontainers test runs. The agent started a `loan-portal-db` container
    and ran the app against it once so Hibernate created the tables.
  - Asked whether Testcontainers could go, since Rancher Desktop has to run anyway. The agent said to keep it: the
    repository test recreates its schema and would wipe a shared database. It suggested `compose.yaml` instead.
  - Fix the table formatting in the learning plan, and turn the daily steps into checkboxes.
- Afternoon, LP-3 in plan mode, then test-first:
  - Pushed back on how "at most 2 decimal places" is checked: I wanted a validator driven by `api.yml`, through the
    generator's mustache templates. Result: `multipleOf` in `api.yml` becomes the project constraint `@MultipleOf`
    through a template override (D-7, TC-9.3).
  - Asked for the top 3 designs for the decimal check (generated annotation, hand-written annotation, request
    interceptor) before going on; kept the generated annotation.
  - Failing tests first (`5bf33da`), then the calculator and the endpoint (`5096b00`), then the README and CHANGELOG
    (`05f6afb`); PR #7.
  - While implementing, the agent found that invalid query parameters gave a 500, not a 400: the generated
    interfaces carried `@Validated`. Fixed with `useSpringBuiltInValidation`.
- Late afternoon, a new session after IntelliJ restarted:
  - "Where were we", then my unanswered question: how can range errors name the field? The agent tested its own
    answer against the running app, found it was wrong (INC-14), and found the setting that works. Naming the field is
    a behaviour change to AC-6 to AC-9, so it waits for a spec change.
  - Postman tests for the repayment API: 24 requests from the worked examples and test cases. To run them from the
    terminal: installed nvm-windows (winget's package source was broken, so from GitHub), Node 26, then newman. Had
    to allow local PowerShell scripts for npm (`Set-ExecutionPolicy -Scope CurrentUser RemoteSigned`).
  - A script to build and deploy to Rancher Desktop with PostgreSQL: `compose.yaml`, a `postgres` Spring profile and
    `scripts/deploy-local.ps1` (PR #8). This covers Day 9's compose step early.
  - Merged PR #7, merged `main` into the LP-1 branch, and merged PR #8.
  - Asked whether I'm liable for a public repository. Added an MIT licence, `SECURITY.md` and a "not for production
    use" note (PR #9), and turned on Dependabot alerts and security updates and private vulnerability reporting. All
    free for public repositories. Set my git email to the GitHub no-reply address.
  - Noticed that the loan-applications Postman collection had no amount validation tests: its only error case broke
    all four fields at once. Added an "Amount limits" folder: the boundaries 1000 and 500000 are accepted, and below,
    above, negative, missing and non-numeric amounts are each a 400. Testing it showed a real gap: a loan application
    accepts and stores `25000.123`, because its amount has no `multipleOf: 0.01` in `api.yml`. Added to the backlog
    as LP-22, not fixed.
  - Noticed that some repayment errors give a useful detail and others only "Validation failure". Decided to fix it
    with the LP-3 totals work on Day 5, which reopens the spec, and added it to the LP-3 backlog item.
  - Postponed my line-by-line review of PR #7 to the next session; the plan's task now links to the PR's diff.
- Also in Claude Desktop, late afternoon: asked whether my Pro subscription covers this learning plan, and the
  cheapest way to use the Claude API.

What it got wrong (and how I caught it):
- **INC-10: a wrong worked example.** A first draft of the spec template gave $3,457.76 total interest for $25,000
  at 6.5% over 48 months; the right figure is $3,457.98. It caught this itself by recalculating with exact decimals.
  In a test, it would have locked in the wrong answer.
- **INC-11: the new path above the existing ones in `api.yml`.** I rejected the edit by accident while asking why
  `/api/loanApplications` didn't come first. New entries go after existing ones.
- **INC-12: quoting on Windows PowerShell.** Text with double quotes passed as a command-line argument (a PR body, a
  commit message) gets split, and the command failed twice. Lesson: pass multi-line text through a file.
- **INC-13: "I don't carry memory between sessions."** Asked where we were, it rebuilt the state from git and the PR
  instead of reading the previous session's transcript, and missed my unanswered question. Caught by asking "do you
  not have a log?".
- **INC-14: advice it hadn't tried.** It recommended a `problemDetail.*` message key that has no effect. It found this
  itself when I asked whether the fix would show the field name, and it tested before writing any code.
- **INC-15: wrong about where a container came from.** It said I had started `loan-portal-db` by hand; the earlier
  session's agent had. It found this while drafting this entry.
- **Unclear instructions for `.env`.** "Copy `.env.example` to `.env` and set POSTGRES_PASSWORD" led to the password
  going into `.env.example`, the committed template. Caught before any commit. Lesson: say which file gets the value
  and which must stay empty.

What I did wrong:
- **Renamed `.env.example` to `.env` in IntelliJ** instead of copying it. The rename refactoring also rewrote every
  reference, including the rule in `AGENTS.md` ("`.env` lists the names"). The agent noticed the changed references
  before starting the containers, and restored the template and references. Lesson: IntelliJ's rename changes more
  than the file; check the diff.

Prompt or command worth keeping:
- "What are the top 3 best designs?": made the agent compare options before building one.
- "will option 1 provide the problem field name and the problem in the rest api response?": a yes/no question that
  made the agent test its own advice, and it was wrong.
- "I was asking a question when intellij restarted, do you not have a log?": transcripts are in
  `%USERPROFILE%\.claude\projects\`, one folder per working directory and one `.jsonl` file per session. Claude
  Desktop sessions started in `C:\dev` are under `C--dev`, not `C--dev-loan-portal`.
- `newman run postman/repayment-estimates.postman_collection.json`: runs a Postman collection from the terminal.
- `.\scripts\deploy-local.ps1 -SkipTests`: builds and starts the app with PostgreSQL in Rancher Desktop.

Time / cost: 6 hours

## Day 3 – Mon 14 Dec – Carry-overs, architecture documents and a security fix
Goal / done when: the pull requests are merged, the app runs on PostgreSQL with no stray containers, and PR #7 is
reviewed. Done: PRs #12 to #16, #18 and #19 merged (#17 closed into #15); the app runs on PostgreSQL with
`loan-portal-db` removed; PR #7 reviewed, with two findings fixed. Not done: my DBeaver and Postman check.

What I asked the agent to do:
- Morning, Claude Desktop:
  - Asked why there was no design document showing how LP-3 fits the architecture, covering security and auth, and
    why it's a monolith. Led to `docs/architecture.md` (arc42-lite with C4-style diagrams), ADRs 0001 to 0003 and
    required design sections in every spec (INC-18, CHG-6).
  - Writing LP-3's Security section, the agent found that a 12-character input such as `annualRate=1E999999999`
    took minutes of CPU before a 400 (INC-17). Fixed with an amount limit and a constant-cost `@MultipleOf`.
  - Rewrote LP-2 in business terms (Draft to Settled, final states, named actions) and added LP-23 Credit check.
  - IntelliJ flagged unformatted tables; added `scripts/format-md-tables.jsh` and a rule (INC-19, CHG-7).
  - Worried that 3 planned hours cost much more of my time: added `scripts/session-time.jsh`, a time line in this
    log, and a memory that the agent flags work beyond the day's plan. Shifted the plan by a day.
- Afternoon:
  - Split the work into pull requests, merged them after their builds passed, and fixed the docs still using the old
    workflow. Agreed a working rhythm: one branch and pull request per task; I review each commit in the desktop
    app's Changes panel, then the pull request before the merge. PR links open in the app's browser panel.
  - A main build failed while downloading Maven; added a CI cache for it (PR #16).
  - Deployment fix (PR #18): the deploy script removes containers compose didn't create and fails unless the app's
    log shows `jdbc:postgresql`; `AGENTS.md` bans `docker run`, and I added deny rules for it (CHG-8).
  - Reviewed PR #7 line by line: the money arithmetic was sound. The agent's pass found two minor gaps and fixed
    them (PR #19): range errors said only "Validation failure", against D-7, and no test pinned `HALF_UP` rounding.
    The first fix failed its tests; the second, an `ApiExceptionHandler`, was checked against the running app.
- Asides: GitHub without an AWS account (nothing in the plan needs one), whether a rate limiter stops DDoS (no; it
  stops one client), where signed contracts would be stored (not yet in the backlog), and whether to keep "generated
  with Claude" in commits (yes: the repository is about working with agents).

What it got wrong (and how I caught it):
- **INC-17: a denial of service it wrote on Day 2.** `BigDecimal.remainder()` slows down as the exponent grows, and
  Bean Validation runs every constraint even after one fails. The agent found it itself while writing the Security
  section I asked for.
- **INC-18: no architecture or security in the spec structure.** Caught by my question.
- **INC-19: unformatted Markdown tables.** Caught by IntelliJ's warnings.
- **INC-20: tested a script in the wrong shell.** It checked the container listing in Bash; Windows PowerShell 5.1,
  which runs the script, dropped the inner quotes, and the first deployment failed.
- **INC-21: the project's permission rules weren't in effect.** The session started in `C:\dev`, so
  `loan-portal/.claude/settings.json` was never loaded, and the agent ran `git branch -D` three times, which those
  rules deny. Found when I asked for the deny list and the agent read the file.
- **INC-22: committed on `main`.** The checkout had switched back to `main` after the branch was created, and the
  agent didn't check before committing. Creating the pull request failed; nothing reached GitHub's `main`.
- **INC-23 and INC-24: weak tests from Day 2.** The error tests checked only the status, so "Validation failure"
  passed against D-7; and no worked example landed on half a cent, so `HALF_EVEN` would have passed. Both minor: no
  amount was ever wrong. The agent found them by calling the running app and recomputing every example under both
  rounding modes.
- **INC-25: repeated INC-14.** The first fix for INC-23 used the `problemDetail.*` message key that INC-14 had
  already shown doesn't work. The tightened tests caught it; the agent hadn't checked the incident log first.

What I did wrong:
- **Looked at `settings.local.json`** when checking the deny rules, and thought there were none. It also had a
  trailing comma, so Claude Code ignored it. Fixed.

Prompt or command worth keeping:
- "My review didn't yield a result, please help": a second pass that ran the app and recomputed the examples.
- "In real life, I review my own commits, then my own PR. It is OK to review twice."
- `jshell -q -R-Dfrom=2026-12-14 scripts/session-time.jsh`: active time for a day.
- `git branch -vv`: local branches whose remote branch is "gone" were merged and can be deleted.

Time: planned 3 h; active 3 h 48 min from `scripts/session-time.jsh` (09:58 to 16:41, 6 h 42 min span; +27%), plus
my time reviewing and testing in IntelliJ. Most of it was unplanned: the architecture documents, the security fix,
the plan shift, splitting into seven pull requests, and Fix 1 of the review, which took about 40 minutes instead of
30 because its first approach failed. The last 53 minutes, after this entry was first written, went to branch
cleanup, interview stories and a prompt lessons document.
Cost: Pro subscription.

## Day 4 – Tue 15 Dec – Spec-driven at feature scale (LP-2 assessment workflow)
Goal / done when: every allowed and forbidden status change has a test; `api.yml`, the README, Postman and
`architecture.md` describe the new workflow; the `AGENTS.md` change is proposed. Done: PR #21 merged, with all 31
acceptance criteria, 61 test cases and 6 properties tested, and the `AGENTS.md` change approved as CHG-17. Not done:
the SQL practice, and one session per task.

What I asked the agent to do:
- Morning:
  - Working rules for agents in `AGENTS.md` (CHG-11), and EARS acceptance criteria and properties `P-n` from Kiro
    (CHG-10).
  - Interviewed me about LP-2 and wrote the spec; asked for the top 3 designs and chose one transition table
    (ADR 0005).
  - Flyway `V1` for the existing schema before LP-2 changed it.
  - Task 1, the state machine, with plain JUnit properties checked in every reachable state. Reviewing it, I asked
    for the status diagram the approved spec lacked (INC-28), which showed that nothing ends a Draft nobody finishes
    (INC-29): abandoned applications now expire after 30 days, and a Withdrawn one can be reinstated as a new Draft.
- Afternoon:
  - Asked why the task list built the service before `api.yml`, against the rules (INC-31), and how to make sure the
    rules are actually applied. Led to `/check-rules`: a reviewer with a fresh context that checks the diff against
    every rule before each commit (CHG-15).
  - Tasks 2, 2b and 3: persistence and history, the daily expiry job, the actions endpoints. Asked whether Spring
    scheduling can replace Quartz, as used at work: ADR 0006, then cited caveats in every ADR (CHG-16).
  - Deployed locally: V2 migrated the two existing rows on PostgreSQL. Calling the endpoints found two bugs the tests
    had missed (INC-35, INC-36).
  - Task 4: README, CHANGELOG 0.0.3, `architecture.md`, a Postman "Actions" folder following the worked examples,
    and the `AGENTS.md` Architecture section (CHG-17). Ran the collection in Postman, reviewed PR #21, merged it.

What it got wrong (and how I caught it):
- **INC-26: the review diff left out the new migration**, because the file wasn't tracked. Caught by me; new files
  are now added with `--intent-to-add` (CHG-12).
- **INC-27 and INC-30: libraries from memory.** jqwik asks not to be used by AI agents; Spring Statemachine is no
  longer maintained. The agent found the first, I found the second; it now checks at the source first (CHG-14).
- **INC-28 and INC-29: gaps in the spec**, no diagram and no end for abandoned Drafts. Caught by me reviewing task 1
  and then the diagram.
- **INC-31: broke the API-first rule** it had in its instructions. Caught by my question.
- **INC-32 and INC-34: stripped indentation** in edits made with scripts, twice. The fresh-context review caught the
  first; writing the prevention in the log didn't stop the second, which a check in its edit script then caught.
- **INC-33: an ADR draft with unchecked claims**, hours after the rule against it (CHG-14). Caught by the review.
- **INC-35: a 409 with two `status` keys**, and **INC-36: times in nanoseconds in memory but microseconds in the
  database**, so a 201 and a later read disagreed. Both found on the running app, not by tests.

What I did wrong:
- **Thought task 3's controller was written by hand**, against the API-first rule. It implements the interface
  generated from `api.yml`, which task 2 changed.

Prompt or command worth keeping:
- "Why did this happen, how do we make sure you actually apply the rules": led to a check, not another rule.
- "At work we use Quartz for job scheduling, is Spring a good replacement": an ADR with sources, not an opinion.
- `/check-rules uncommitted`: the fresh-context review before a commit.
- The lesson of the day: written rules didn't change the agent's behaviour (INC-31, INC-33, INC-34); automatic checks
  did (the reviewer, the edit script's check, the running app).

Time: planned 3 h; active 4 h 40 min from `scripts/session-time.jsh` (09:52 to 17:12, 7 h 20 min span; +56%), plus
my time running tests in IntelliJ and Postman. The extra time went to unplanned work: the configuration changes
CHG-10 to CHG-17, ADRs 0005 and 0006 and the caveats, expiry and reinstating, review rounds before each commit, and
the two fixes found on the deployment.
Cost: Pro subscription.

## Wed 16 Dec – Short day: plan shift, carry-over decisions, a tighter incident log
Not a plan day: errands and other work left little time, so Day 5 moved to Thu 17 Dec. Done: PRs #23 to #28 merged.

What I asked the agent to do:
- Shift the plan by a day and check the Week 2 header. Days 5 to 25 moved one working day; the headers kept their
  date ranges. I asked why a week starts on a Tuesday: there was no good reason, but I kept it as it is.
- The two decisions carried over from Day 4, done early from Day 5:
  - The agent's edit script moved into `scripts/edit.jsh`, with an `AGENTS.md` rule that scripted Java edits go
    through it (CHG-18). Its check, run over all of `src/`, found test lines in `LoanApplicationMapperTest` that had
    lost their indent in LP-2; fixed in PR #24.
  - Business dates are to use the lender's time zone, Australia/Sydney. Checking the code showed the UTC "today"
    rejects a signature dated today before 11:00 Sydney time (INC-37). The fix is on Day 6.
- Told the agent the incident log was full of descriptions that made no sense to me, and that small slips caught
  during the work are not incidents. Incidents are now logged only when a mistake could have done real damage, each
  as a short root cause analysis (CHG-19).
- Afternoon: review the backlog and my interview stories against a backend job description (event pipelines,
  metering, many customers on one system, reliability at scale). Four backlog items came out of it: LP-24 many
  lenders, LP-25 an application event stream, LP-26 usage metering and a billing ledger, LP-27 a public partner API.
  Six suggestions went into the stories doc, for me to accept or reject.
- Plan the front end in VS Code: my IntelliJ is Community, which doesn't do Angular. Checking versions showed
  Angular 20 was out of support, so the plan now uses Angular 22, with setup steps before Day 20 (PR #26).
- Schedule the four items: Week 7, Days 25 to 30, for LP-24, LP-25 and LP-27, and LP-26 as a fourth Level 4 week
  (PR #27). Then Prove it moved to Day 31, so the write-up covers the platform week (PR #28). The plan now ends
  Thu 28 Jan, and Level 4 starts Fri 29 Jan.

What it got wrong (and how I caught it):
- **INC-37: UTC dates for a lender in Sydney**, from the LP-2 design. Caught by the agent while checking the
  carry-over decision, before any user hit it.
- **Logged slips as incidents**, such as a cosmetic indent and a miscounted line total that it had copied from the
  reviewer without checking. Caught by me; the new rule stops it (CHG-19).
- **Week 7 tasks that broke rules**: paging the internal lists without a spec change, LP-25 never merged, and an
  isolation option that doesn't run on H2. Caught by the rules review during the work, before the commit, so not
  incidents under CHG-19.

Prompt or command worth keeping:
- "We only add lines when there was a real incident with issues that could have caused damage": a rule with a bar,
  not more description.
- "What caused" the lost indent: asking for the cause, not the symptom, showed it was the INC-32 mistake, a task earlier.

Time: planned 3 h; active 1 h 15 min from `scripts/session-time.jsh` (14:27 to 16:34, 2 h 07 min span; -58%), a
short day by choice, plus my time running the mapper test in IntelliJ.
Cost: Pro subscription.

## Thu 17 Dec – Not a plan day: a smaller loan system, and a new product's plan
Not a plan day: Day 5 moved to Fri 18 Dec. I reviewed an idea for a separate product, which will read loan-portal's
data, against this plan; its plan and design are in its own private repository. Done: PR #30 merged.

What I asked the agent to do:
- Explain the requirements format we use: EARS acceptance criteria since CHG-10, and LP-3's older Given/When/Then.
- Work out what loan-portal needs to support the other application, what we can drop, and the days saved. We went
  through it in several rounds: screens to enter data, exports, an event stream to keep a copy in sync, no writing
  into loan-portal, a badge on a button, documents, and a field-level change history.
- Choose the document storage: object storage was new to me, so I asked what it is on a laptop and whether it's free.
  SeaweedFS (Apache-2.0, maintained); MinIO's repository is archived.
- Rewrite the plan (PR #30): 27 days instead of 31, ending Fri 22 Jan. Dropped LP-5, LP-7, LP-8, LP-9, LP-13, LP-19,
  LP-27 and Gradle; deferred LP-24 and LP-26; moved out LP-12, LP-14 and LP-15; added LP-28 to LP-31.

What it got wrong (and how I caught it):
- **The public files said too much about the other application**: read together, the plan and backlog described the
  idea. Caught by the rules review before the commit and rewritten neutrally; not an incident under CHG-19, because
  nothing reached `main`.
- **The plan still named MinIO for the log vault** on Day 17 (now 16), though its repository is archived. Found
  while rewriting; the day now names SeaweedFS if it supports Object Lock, or another free store that does.
- **A failed file write ran an old script**, which duplicated four backlog items. Seen straight away and restored
  before anything was committed.

Prompt or command worth keeping:
- "List the dropped items to double check": seeing everything we'd lose in one list made me keep two items I
  would have lost, and ask what an anti-corruption layer is and whether it was really lost.

Time: planned 3 h; active 1 h 10 min from `scripts/session-time.jsh` (13:54 to 16:12, 2 h 17 min span; -61%), not
a plan day.
Cost: Pro subscription.

## Day 5 – Fri 18 Dec – Custom commands as skills, and the status history endpoint
Goal / done when: the endpoint is built through my command without manual fixes to its steps, and `/eod` produces
the log draft and the plan update. Partly done: the skills are written, and the endpoint followed `/new-endpoint`'s
steps, but by hand: the session started in `C:\dev`, where the project's skills don't load.

What I asked the agent to do:
- Morning: remove a personal note from a public document and log it (INC-39); add a personal-details check to every
  rules review (CHG-20); reorder the plan to put feature work first (PR #34).
- A spec template in `docs/specs/_template/`, and the skills `/spec`, `/new-endpoint` and `/commit` (CHG-21).
- LP-2 status history: I reviewed the query and asked for newest first (`ORDER BY id DESC`). Spec approved and
  committed first, then `api.yml`, failing tests (exactly the two expected), the service, docs and Postman.
- The skill `/eod`, and merges that delete their branches (`--delete-branch`, CHG-22).

What it got wrong (and how I caught it):
- **INC-39: a personal note in a public document**, public for a week. Caught by me.
- Slips caught before any commit: the spec status still said Approved (the review); the `AGENTS.md` line about
  `--delete-branch` claimed more than gh's manual (the review); a reformatted Postman file and a merged list (the
  agent, from the diff).
- It asked me for an SQL query the endpoint didn't need. Caught by my question.

Prompt or command worth keeping: "Any security, audit related or otherwise important but non functional tasks
should stay and if they take a long time, they can be queued to the end."

Time: planned 3 h 10 min; active 1 h 38 min (from `scripts/session-time.jsh`, span 09:53-14:46), plus test runs in
IntelliJ and reading. About an hour went to waiting for the usage limit to reset.
Cost: Pro subscription.

## Day 6 – Tue 22 Dec – Skills
Goal / done when: the project's skills run as real slash commands from a session started on `C:\dev\loan-portal`;
two new skills, `tests-from-acceptance-criteria` and `money-and-rounding`, are committed and the agent picks them up on
LP-3 without being told; and LP-2 accepts a signature recorded before 11:00 Sydney time with that day's date. Done,
except that the Sydney change is on LP-2's open pull request (#38), not yet merged.

What I asked the agent to do:
- Take the dates out of the plan from Day 6 on, because the holidays will skip days (PR #37).
- Make the pull request my review point: "commit, push and open the PR" in one go, shown in the browser pane, and
  merge only when I say "merge the PR"; a named git step needs no second confirmation (CHG-23, PR #39).
- Run `/new-endpoint` as a real slash command on LP-2's list filtered by status (PR #38). In review I asked why
  there were two repository methods for one query and had them made into one, made every list newest first, renamed
  `LISTED` to `NON_EXPIRED_STATUSES`, and asked where the service method for the status filter was. Then "fix the
  skill" from what that run showed (CHG-24).
- LP-2 business dates in the lender's time zone, Australia/Sydney (AC-38, AC-39, INC-37), with a startup check that
  rejects a bad zone. The JVM's default zone is fixed to UTC whatever the host's zone, and business dates take
  Sydney from the `Clock` (ADR 0007). TC-38.2 accepts a signature dated today before 11:00 Sydney time, while UTC
  is still yesterday (PR #38).
- The skills `tests-from-acceptance-criteria` (CHG-25) and `money-and-rounding` (CHG-26). The first came from my
  rule: acceptance criteria drive the tests, the spec files stay in step, and some changes need my approval.
- LP-3: rewrite the acceptance criteria in EARS form and add property tests (PR #40). I only named the task; the
  agent loaded both new skills by itself. AC-16 and AC-17 were split out, and properties P-1 to P-5 run in plain JUnit
  on 64 boundary combinations and 300 seeded random inputs: 1,820 of the 2,089 test runs, all passing.

What it got wrong (and how I caught it): no incident today. Slips caught before they were merged:
- On `/new-endpoint`: a second repository method where one could serve, and a constant named after what it was used
  for, not what it holds. Caught by me in review.
- The plan's example property, "the final repayment never exceeds the monthly one", is false for this spec (W-1,
  W-3, W-6, W-8 and W-9) and was about part 2, which was cut. Caught by the agent against the worked examples.
- The LP-3 rules reviews found an AC that still held two behaviours, a changed AC without its mark, test cases and a
  Postman description left behind by the AC change, a new file not shown in the diff, and a property test that went
  further than its property. The agent's own draft used `Math.pow`, a `double`, in a test. All fixed before the commit.
- It asked me again after I had said "merge PR 37", and offered a new session for LP-3 when one wasn't needed. Caught
  by me.

Prompt or command worth keeping: "the only thing I can think of is that acceptance criteria must drive change in
tests. If acs change, the tests should, too. All specs files should sync, and some require my approval."

Time: planned 3 h 15 min; active 3 h 15 min (from `scripts/session-time.jsh`, span 09:57-13:38), plus test runs in
IntelliJ and reading the pull requests. On plan.
Cost: Pro subscription.

## Day 7 – Tue 22 Dec – Subagents (LP-4 part 1: roles)
Goal / done when: two project subagents are committed, a read-only `code-reviewer` and a `test-writer` that writes
tests from acceptance criteria only; ArchUnit tests fail the build when an `AGENTS.md` architecture rule is broken;
the LP-4 roles spec (Lending officer, Assessor, Manager and a read-only role for other systems) is approved before
any code; every endpoint enforces those roles, with the tests written by `test-writer`; and the reviewer subagent
found at least one real issue before my own review and the merge. Partly done: the subagents, ArchUnit and the spec
are merged or approved, and every endpoint checks the token and roles on PR #43; the action's role, Keycloak and the
reviewer's pass move to Day 8.

What I asked the agent to do:
- Write the `code-reviewer` and `test-writer` subagents (CHG-27), and add ArchUnit tests for the architecture rules
  (CHG-28); both on PR #42, merged. I broke a rule on purpose with a `@RequestMapping` on a controller: the build
  failed with the rule's message.
- Move the planned security-reviewer subagent to Day 22.
- Write the LP-4 spec. I chose Keycloak tokens over HTTP Basic, self-issued tokens and Spring Authorization Server
  (ADR 0008), gave the applicant's actions to the lending officer, let every role see all applications for now, and
  left recording the user to Day 8's audit log.
- Implement LP-4 tasks 1 to 4 on PR #43: `api.yml`, a skeleton, `test-writer`'s 24 failing-first tests, then the
  security configuration that makes them pass (2148 tests, no failures).

What it got wrong (and how I caught it):
- It wrote the task 2 code before `architecture.md` or the design said anything about it, and named a class
  (`UserRole`) the design didn't have. I asked whether that wasn't the cart before the horse; it updated the
  architecture and the design first, with my approval for `UserRole`, and committed them ahead of the code.
- `/check-rules` caught that its decoder fetched Keycloak's keys through a builder the design's evidence didn't
  cover, and that it had added an error-page rule the design didn't have. It went back to Spring's own builder,
  removed the rule (task 6 checks whether it's needed), and asked me to approve the new wording of D-2.
- Smaller slips it caught itself: a merge commit message without the ticket number (fixed before the push), and a
  `sed` that stripped a file's CRLF line endings.
None reached a commit, so no incident.

Prompt or command worth keeping: "I'm not comfortable with adding code that is not even in the architecture and
design docs - isn't that like cart before the horse?"

Time: planned 3 h 45 min; active 5 h 47 min (from `scripts/session-time.jsh`). The spec took most of the extra time
(choosing Keycloak and writing ADR 0008, which weren't planned, and five review rounds), then putting the
architecture before the code, and three review rounds on task 4. LP-4 tasks 5 to 8 move to Day 8.
Cost: Pro subscription.

## Day 8 – Wed 23 Dec – Hooks (LP-4 part 2: permissions and audit log)
Goal / done when: hooks fire as expected and every access rule has a test. Done: every access rule has a test and
LP-4 is merged (PRs #43, #44 and #45); the hooks were finished on Mon 28 Dec, on Day 8 (CHG-29).

What I asked the agent to do:
- Finish LP-4 part 1: task 5 (the action's role in the service), then the reviewer's pass on PR #43, merged.
  At my request, Keycloak in compose and the docs went in a second pull request, PR #44, with its own review,
  merged. I asked for signing keys of at least 2048 bits, configurable (`loanportal.security.min-key-length`).
- Write and build LP-4 part 2 on PR #45: the approval limit as a setting (250000.00), who made each change
  (`changedBy`), the actions list filtered by role, and an insert-only `audit_event` table for status changes,
  403s and rejected tokens. Spec first (approved), then `test-writer`'s failing tests (4233, 714 failing as
  predicted), then the code, until all 4234 passed.
- Check it in the running app with real Keycloak users (W-14 to W-19), and prove `@Immutable` stops updates: I
  ran TC-24.2 with and without it, and it failed without it.
- Post the `code-reviewer`'s reports on the pull requests as line comments; I approved 5 of PR #45's 7 fixes.
- On Mon 28 Dec: "no more moving around please, just finish day 7 and 8". The hooks (CHG-29): edits to `.env`,
  `target/` and `*MapperImpl.java` are blocked, and a background `test-compile` after each Java edit wakes the
  agent with the errors; tested by piping hook input and live (a blocked write, a broken probe file). Then the day's
  LP-1 list: the review-on-the-PR rule (CHG-30), the coverage gate item, the GitHub actions bumped to their latest
  majors (PR #44's build warned that Node.js 20 is deprecated), `dependabot.yml`, and a check of everything else
  pinned. The plan's note for the AI work (Ollama, Spring AI or LangChain4j), written on 24 Dec and not yet
  committed, goes in with its sources checked.
- After the version check I first said "we do the upgrade only if our planned features require it or there are
  vulnerabilities to fix", then asked for industry practice and chose "Keep dependencies supported and close to
  current" instead: small steps through Dependabot's own pull requests, and upgrades before a line's end of support.
  So `dependabot.yml` stays, and the bumps it finds come as their own pull requests, not in this one.
- The SQL practice assumed an N+1 that this code can't have: no entity has a JPA relation. I asked whether that was
  a bug or a feature (a feature, but undocumented), and had it recorded as ADR 0009. The adapted SQL practice and
  the feature prefix on test names need extra time, so they went to the end of the plan at my request.

What it got wrong (and how I caught it):
- INC-41: error dispatches answered 403 or 401 instead of 500; it reached `main` and was fixed in PR #44. Caught
  by the `code-reviewer` on PR #43.
- INC-42: anyone can make it write an audit row per made-up token, so a flood can use up the database
  connections. Caught by the `code-reviewer` on PR #45; recorded as a risk, for rate limiting at a gateway.
- INC-40: the token check dropped Spring's `typ` check and accepted tokens without `exp` (PR #43, caught by the
  reviewer before `main`).
- Smaller slips caught on the way: a test case (TC-18.2) that contradicted the design, an unspecified field in
  the 403 body, a stale settings class, and a wrong "LP-11" claim that `/check-rules` caught.

Prompt or command worth keeping: "this is a greenfield project, how did we end up with such old libs?"

Time: planned 3 h; active 5 h 45 min (from `scripts/session-time.jsh`). Planned work took longer: part 2's spec
(three review rounds), task 15's running-app checks (three rounds of 5-minute tokens) and the review's 5 fixes.
Not planned: splitting part 1 into PR #44, the key length setting, and the Postman, coverage and dependency
questions. The hooks and the rest of the day's LP-1 list were finished on Mon 28 Dec (PR on `lp-1-day-8`).
Cost: Pro subscription.

## Day 9 – Mon 28 Dec – Using MCP servers
Goal / done when: both servers are connected and documented. Done: ADR 0010 accepted, README section, PR #51 merged.

What I asked the agent to do:
- Explain MCP and DBHub, and start with the design, before building anything. I approved ADR 0010, then it built two
  read-only servers: DBHub for PostgreSQL and GitHub's own.
- Test them. I ran the set-up, created the GitHub token, and queried both from Claude Code. The database login can't
  write, and GitHub answered 403 to a write with the token.
- Collect the features cut from the plan into a Post-MVP list, so the effort isn't lost.
- Add a password script, a pull request template, feature prefixes on test names, and a CI check that specs and tests
  name the same test IDs.
- Move `api.yml` from OpenAPI 3.1 to 3.0 (ADR 0011), after I asked "should we use beta?". The generated code stayed
  the same. New rule: avoid beta versions unless an ADR explains why (CHG-39).
- Add two whole-project reviews to the plan (Days 11 and 21).
- SQL practice: on 50,000 rows, an index on (status, created_at) read 23 buffers and the reverse order 26. The equality
  column goes first, then the sort column.
- Review and merge Dependabot's updates: openapi-generator 7.29.0 (PR #47) and Spring Boot 4.2.1 (PR #50). I asked for
  one pull request instead of several, so PR #52 replaced #48 and #49: Maven 3.10.3 and Maven Wrapper 3.4.0.

What it got wrong (and how I caught it): no new incident.
- It first recommended staying on OpenAPI 3.1, although the generator's support for it is beta. I questioned it.
- It said PostgreSQL refused every write by the reader; a review found gaps (large objects, the `postgres` database),
  closed before the commit.
- The code review of PR #51 had 5 findings, 1 major: the new ID check could count a test case that had no data row. A
  second review found 5 more in the fixes, and a third found 5 (2 major): 4 ways a later change could get past the
  check, and one false alarm. Those last 5 are listed on PR #51 and not fixed yet.
- Its instructions for connecting the servers sent me through the wrong windows until I said I was lost.

Prompt or command worth keeping: "my point is - should we use beta?"

Time: planned 3 h; active about 2 h 58 min from 12:09 (`scripts/session-time.jsh` counts the whole date, which
includes Day 8's morning). Not planned: the Post-MVP list, the OpenAPI move, the beta rule, the test name prefixes and
the dependency updates.
Cost: Pro subscription.
