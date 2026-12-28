# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

The project instructions are tool-agnostic and live in `AGENTS.md`, so other agents can read them too:

@AGENTS.md

## Claude Code only

- Permissions are in `.claude/settings.json`; commands, skills, subagents and hooks go under `.claude/` as they are
  added. Changing any of them is an AI configuration change (see "AI incidents" in `AGENTS.md`).
- Hooks (`.claude/hooks/`, CHG-29, CHG-34 to CHG-36): an edit to `.env`, anything under `target/` or a `*MapperImpl.java` is blocked;
  after an edit to Java code, `api.yml` or the generator templates, a background `test-compile` reports any compile
  error. They don't see files written by shell commands.
- Put instructions that apply to any agent in `AGENTS.md`, not here.
