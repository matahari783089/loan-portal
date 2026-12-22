---
name: commit
description: Write an LP-n commit message from the staged and unstaged changes, show it, and commit only on the user's approval. Never pushes.
argument-hint: "[what this commit is about, if the diff doesn't say]"
disable-model-invocation: true
allowed-tools: Bash(git branch --show-current), Bash(git status *), Bash(git diff *)
---

Current branch: !`git branch --show-current`

Status:
!`git status --short`

Diff summary:
!`git diff HEAD --stat`

Commit the changes above, following `AGENTS.md`. Extra context from the user: $ARGUMENTS

1. **Branch:** if the branch is `main`, stop: never commit to `main` (INC-22).
2. **Files:** run `git add --intent-to-add` on new files that belong in the repository, and list any file that holds
   secrets or personal information (`.env`, credentials, exported documents) instead of adding it (INC-26).
3. **Review:** if `/check-rules` hasn't passed on exactly this diff, run it now and show its report.
4. **Message:** take the ticket from the branch name (`lp-2-...` is `LP-2`). Subject: `LP-n: <imperative summary>`,
   at most 72 characters. Body, wrapped at 72: what changed and why, not a list of files. End with the attribution
   line this session's instructions give, if any. Write it to a file in the `claude-md` folder of the system temp
   directory: work out its full path first, because the Write tool doesn't expand `$TEMP`.
5. **Show and wait:** show the message and `git status --short`, and ask the user to approve. On approval, stage the
   files, check the branch again, and run `git commit -F <file>` (PowerShell drops inner quotes, so never `-m`;
   INC-12, INC-20). Never push. This wait is for a commit the user starts by hand with `/commit`; `/spec` and
   `/new-endpoint` follow steps 1 to 4 and then commit without it, because the pull request is the review point
   (CHG-23).
