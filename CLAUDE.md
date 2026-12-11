# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

The project instructions are tool-agnostic and live in `AGENTS.md`, so other agents can read them too:

@AGENTS.md

## Claude Code only

- Permissions are in `.claude/settings.json`; commands, skills, subagents and hooks go under `.claude/` as they are
  added. Changing any of them is an AI configuration change (see "AI incidents" in `AGENTS.md`).
- Put instructions that apply to any agent in `AGENTS.md`, not here.
