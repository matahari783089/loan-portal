---
name: spec
description: Write or update the spec for a backlog item (LP-n) from the template, then stop for approval. Never writes code.
argument-hint: "<LP-n> [what changes, for a behaviour change]"
disable-model-invocation: true
---

Write the spec for this work in the loan-portal repository, following `AGENTS.md` ("Specs and changes"):

$ARGUMENTS

1. **Read first:** the backlog item in `docs/backlog.md`, `AGENTS.md`, `docs/architecture.md` and the ADRs it cites,
   and any existing spec for the item in `docs/specs/LP-n-*/`. Search `docs/ai-incident.md` for incidents that touch
   this kind of work and say which apply.
2. **Say which kind of change it is** (new feature, behaviour change or fix) and why. A fix needs no spec change:
   stop and say so.
3. **New feature:** copy `docs/specs/_template/` (not its README) to `docs/specs/LP-n-<short-name>/` and fill in every
   file. **Behaviour change:** edit the existing spec in place: add new IDs after the last one, never renumber, and
   mark changed criteria "(Behaviour change: today ...)". If the change was listed under "Out of scope", move it in.
4. **Write it:**
   - acceptance criteria in EARS form, one behaviour each, covering errors as well as success;
   - every design section filled in, or one line saying why it doesn't apply;
   - worked examples worked out by hand, properties where they hold, and a test case for every criterion;
   - a task list whose first task is the `api.yml` change, if the API changes.
   Set the status to Draft. Ask, don't guess, when the backlog doesn't answer a question; list the questions at the
   end.
5. **Review:** run `/check-rules` on the spec folder, fix what it finds, and show its report.
6. **Stop for approval.** Summarise the spec in a few lines, list any open questions, and wait. Don't write tests or
   code, and don't commit before the user approves. Once they do, commit the spec by following steps 1 to 4 of
   `.claude/skills/commit/SKILL.md`, then stage, check the branch again and run `git commit -F <file>` without waiting
   for approval; push, and open the ticket's pull request with `gh pr create --body-file <file>`, or add to the one
   already open for it today (CHG-23).
