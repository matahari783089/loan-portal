---
name: eod
description: End of day. Checks loose ends, today's security and rules issues, ticks the plan, reports the time and drafts the agent-log entry. Never commits, pushes or merges.
argument-hint: "[anything about today the transcript doesn't show]"
disable-model-invocation: true
allowed-tools: Bash(git branch --show-current), Bash(git status *), Bash(git branch -vv), Bash(git stash list)
---

Current branch: !`git branch --show-current`

Status:
!`git status --short`

Local branches:
!`git branch -vv`

Stashes:
!`git stash list`

Close the day, following `AGENTS.md`. Extra context from the user: $ARGUMENTS

Today's day is the first unticked day in `docs/learning-plan.md` whose date is today or earlier. Report each step
before starting the next.

1. **Loose ends:** uncommitted changes, stashes, unpushed branches, and open pull requests with their checks
   (`gh pr list`, `gh pr checks`). Merges delete their branches (`gh pr merge --squash --delete-branch`), so list
   only leftovers: local branches whose remote branch is "gone", with the command to delete them; never delete a
   branch yourself. List unmerged branches and stashes and ask what to do with each.
2. **Security:** review only today's changes, the diff since the day's first commit, for secrets, personal details
   (the `rules-reviewer` checklist), unsafe input handling and missing authorisation. List open Dependabot alerts
   with `gh api repos/{owner}/{repo}/dependabot/alerts --jq '.[] | select(.state=="open")'`. Report; don't fix.
3. **Rules:** in today's commits, find code changed without a spec update, `CHANGELOG.md` not updated, Markdown tables
   not formatted, and an agent mistake from today that meets the incident bar in `AGENTS.md` but isn't in
   `docs/ai-incident.md`.
4. **Learning plan:** tick today's tasks that are done, each with its evidence (commit, pull request or file); move
   unfinished ones to the next day. Show the change as a proposed diff and wait for approval before editing.
5. **Time:** run `jshell -q scripts/session-time.jsh` and report planned (180 min, or the day's own figure) against
   active time. If the day ran over, name what took the extra time and whether it was planned.
6. **Log:** draft today's `docs/agent-log.md` entry in the format at the top of that file, with the time from step 5
   and the INC IDs from step 3. Show it and wait for the user to edit or approve it before writing it.
7. **Summary:** done, still open, and the first thing tomorrow.

Never:
- commit, push or merge, or delete a branch or a stash;
- run Maven tests: ask the user to run them in IntelliJ;
- change the plan (step 4) or the log (step 6) without the user's approval.
