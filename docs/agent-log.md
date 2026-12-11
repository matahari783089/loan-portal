# Agent log

One entry per day. This is your evidence for interviews: what you asked, what the agent got wrong, how you caught it.

```markdown
## Day N – <date> – <topic>
Goal / done when:
What I asked the agent to do:
What it got wrong (and how I caught it): (log each in ai-incident.md and give its INC-n ID here)
Prompt or command worth keeping:
Time / cost:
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
