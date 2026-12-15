---
name: check-rules
description: Review a plan, spec or diff against every rule in AGENTS.md with a fresh-context reviewer. Run before asking for approval of a spec, and before every commit (AGENTS.md, CHG-15).
argument-hint: "[uncommitted | staged | <commit range> | <spec folder or file>]"
context: fork
agent: rules-reviewer
background: false
---

Review this work in the loan-portal repository against every rule in `AGENTS.md`, as your instructions describe:

$ARGUMENTS

How to read that:

- `uncommitted`, or nothing at all: the working tree. Use `git status --short` and `git diff HEAD`, and read new
  files in full (files added with `git add --intent-to-add` show in `git diff HEAD`).
- `staged`: `git diff --cached`.
- A commit range such as `main..HEAD`: `git log --oneline` and `git diff` over that range.
- A spec folder or file, such as `docs/specs/LP-2-assessment-workflow`: the plan in it, especially the task list in
  `code.md` and the order of its tasks.

Also check the current branch with `git branch --show-current`: work must not be on `main`.
