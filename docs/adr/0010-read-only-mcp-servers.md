# 0010 AI agents read the database and GitHub through read-only MCP servers

**Status:** Accepted, 28 Dec 2026 (Day 9). The user approved the design the same day. The checks under "To confirm
during set-up" passed, except that `scripts/deploy-local.ps1` wasn't run with the secrets missing.

## Context

MCP (Model Context Protocol) is a standard way to give an AI agent tools. An MCP server is a small program between the
agent and one system: it offers a fixed list of actions, and the agent can call only those. Day 9 of the [learning
plan](../learning-plan.md) connects two, for PostgreSQL and for GitHub.

The agent already reaches both systems through the shell, with more power than reading needs:

- **PostgreSQL:** `psql` inside the compose container, as `loanportal`. That is the database's only user, and a
  superuser: it can change or drop anything, including `audit_event`, which the app only ever inserts into.
- **GitHub:** the `gh` command with the user's own login, which can also push and merge.

So the aim is less power for everyday reading, not new abilities. `gh` already covers GitHub reading well, so the
GitHub server's main value is practice with MCP.

This is a developer tool on one machine. It isn't part of loan-portal and is never deployed with it.

## What the servers must do

1. **Read only:** inspect the schema, run read queries and explain plans; read this repository's pull requests, their
   reviews and their checks.
2. **Limits that hold when the agent or the server is wrong:** PostgreSQL and GitHub refuse a write themselves.
3. **No secret in the repository or in the conversation.**
4. **Run like the rest of the project:** from `compose.yaml`, at fixed versions, on a developer's machine only.

## Options considered

### How the agent reads

1. **Keep the shell only.** Nothing to add, but everyday reading keeps using a superuser and a login that can merge.
2. **MCP servers with the existing logins,** relying on each server's read-only mode. Less to set up, but one bug or
   wrong setting in the server gives back full power.
3. **MCP servers with logins that can only read,** and the server's read-only mode as a second layer.

### Which PostgreSQL server

Each checked on 28 Dec 2026 at its repository. The project runs PostgreSQL 16; whether the chosen server works with it
is confirmed during set-up.

| Server                                                                 | Licence    | Latest release      | For                                                                                                                                                                                                                                                                                                                                  | Against                                                                                                           |
|------------------------------------------------------------------------|------------|---------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------|
| [DBHub](https://github.com/bytebase/dbhub)                             | MIT        | 2.9.0, 27 Dec 2026  | Two tools by default; query timeout and row limit; read-only mode checks each statement, then runs it in a `READ ONLY` transaction ([read-only mode](https://dbhub.ai/docs/config/read-only-mode)); has a Docker image; lists PostgreSQL 15 as its tested version ([supported databases](https://dbhub.ai/docs/supported-databases)) | Can write unless its configuration file says `readonly = true`; two releases on 27 Dec alone                      |
| [Postgres MCP Pro](https://github.com/crystaldba/postgres-mcp)         | MIT        | 0.4.0, 25 Dec 2026  | Performance analysis, useful for the SQL practice; has a restricted, read-only mode; has a Docker image; "Postgres 15 and later are supported and tested" (its README)                                                                                                                                                               | Its examples use the unrestricted mode, which can write; the release before was in May 2025                       |
| [MCP Toolbox for Databases](https://github.com/googleapis/mcp-toolbox) | Apache-2.0 | 1.21.0, 18 Dec 2026 | A release every one to two weeks                                                                                                                                                                                                                                                                                                     | Built for many kinds of database, more than this project needs; the PostgreSQL versions it supports weren't found |

The original reference server, `@modelcontextprotocol/server-postgres`, is
[archived](https://github.com/modelcontextprotocol/servers-archived) and no longer maintained, so it isn't an option.

### Which GitHub server, and how it signs in

GitHub's own server, [github-mcp-server](https://github.com/github/github-mcp-server) (MIT, 2.4.2 of 22 Dec 2026), has
a read-only mode that leaves out every write tool. It can sign in with:

1. **A fine-grained token** the user creates, with read permissions on this repository only. A write is then refused
   by GitHub. The token has to be stored and renewed. GitHub lists calling the Checks API among the things these
   tokens can't do ([Managing your personal access
   tokens](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens)),
   so check results may have to come from the workflow runs, which the Actions permission covers.
2. **Sign-in through the browser.** The token is kept in memory only, but signing in is needed again after every
   restart ([OAuth login](https://github.com/github/github-mcp-server/blob/main/docs/oauth-login.md)), and the access
   isn't narrowed to this repository by us.

## Decision

Logins that can only read (option 3), DBHub, and GitHub's server with a fine-grained token.

- **Database user.** A new PostgreSQL user, `loanportal_reader`: not a superuser, owning nothing, with `SELECT` on the
  tables in `public` and on tables Flyway adds later (`ALTER DEFAULT PRIVILEGES`). PostgreSQL also lets every user
  create temporary tables by default ([Privileges](https://www.postgresql.org/docs/16/ddl-priv.html)); the script
  takes that away, once we've checked that the app doesn't need it. The user is created by a script in the repository,
  run once per database by the user and safe to rerun, not by a Flyway migration: it is a developer's tool, not part
  of the application's schema, and H2 doesn't need it.
- **GitHub token.** Fine-grained, with an expiry date and read permissions on this repository only: contents, pull
  requests and Actions. The user creates it; the agent never sees it.
- **Second layer.** DBHub's configuration file, in the repository, sets `readonly = true`, a query timeout and a row
  limit. GitHub's server runs with `GITHUB_READ_ONLY` and only the toolsets for repositories, pull requests and
  Actions; its lockdown mode is on, because this repository is public and anyone can comment on it.
- **Running them.** Both are services in `compose.yaml` under a profile of their own, so a normal deployment doesn't
  start them. Claude Code starts each when it needs it with `docker compose run`, and talks to it over standard input
  and output, so no port is opened. Each image is pinned to a version.
- **Configuration.** `.mcp.json` in the repository names the two commands and holds no secret. In an interactive
  session, Claude Code asks the user to approve a project's servers before it first uses them ([Claude Code,
  MCP](https://code.claude.com/docs/en/mcp)).
- **Secrets.** The database user's password and the token are in the git-ignored `.env`, which compose reads.
  `.env.example` lists their names. A deployment without them must still work, so `compose.yaml` can't mark them as
  required with `${NAME:?}` as it does the others: compose checks that for the whole file, even for a service that
  isn't started.
- **Data.** Query results are sent to the AI model's provider. Only the local database with synthetic data is ever
  connected, never one with real applicants.
- **The shell stays.** `gh` is still needed to open and merge pull requests, and `psql` as the owner for maintenance.
  `AGENTS.md` gets a rule: read the database through the MCP server, and use the owner's login only for what reading
  can't do, saying so first.
- **Records.** `.mcp.json` and the `AGENTS.md` rule are AI configuration, so they get a CHG row in
  [ai-incident.md](../ai-incident.md). The README describes both servers and their permissions.

## To confirm during set-up

Each is tried, not assumed (INC-14, INC-16):

- As `loanportal_reader`, an `INSERT`, `UPDATE`, `DELETE`, `TRUNCATE`, `CREATE TABLE` and `CREATE TEMP TABLE` in
  `psql` are each refused by PostgreSQL, and a table added after the user is created can be read.
- Through DBHub, a schema query on PostgreSQL 16 works, a write is refused, and nothing can be read with an empty
  password.
- The GitHub token can read this repository's pull requests, and their checks or, failing that, their workflow runs. A
  write with it is refused by GitHub: the user tries one, for example a label on a test pull request.
- Claude Code can talk to both servers through `docker compose run` on Windows.
- `docker compose up` and `scripts/deploy-local.ps1` work with neither secret set, and start neither server.

**Results,** from throwaway compose projects unless a line says otherwise, on Windows with PostgreSQL 16.16, 28 Dec 2026:

- Passed: as `loanportal_reader`, each of the writes above, creating large objects and connecting to the `postgres`
  database were refused by PostgreSQL; a table created after the user could be read.
- Passed: through DBHub, schema and read queries worked, writes were refused, a 20-second query was stopped after 15,
  and 1,000 rows were cut to 200. With no password, DBHub stops before it connects.
- Passed: with no token, GitHub's server lists only read tools and every call gets a 401.
- Passed: `docker compose config` lists only the usual three services without the `mcp` profile, and `up --remove-orphans`
  leaves a running server alone. With neither secret set, the compose file is still valid.
- Passed: on the user's own compose database, DBHub signs in as `loanportal_reader`, which can read all four tables and
  has no write permission on any; the app still answers.
- Passed: on the user's own setup, Claude Code used both servers on Windows. Through `loan-portal-db` a query ran as `loanportal_reader`. Through
  `loan-portal-github`, with the user's token, it listed the newest pull requests and read PR #51's two passing builds.
- Passed: GitHub refused a write with the user's token, a request to create a label, with a 403.
- Partly checked: `scripts/deploy-local.ps1 -SkipTests` ran to the end on the user's own compose project, with both
  secrets set. It starts only the usual three services, because the servers are in the `mcp` profile. It wasn't run with
  the secrets missing; only the compose file was checked that way.

## Consequences

- Everyday reading can't change data or the repository, whatever the agent is told or gets wrong.
- Other agents that support MCP can use the same servers, though each has its own configuration file.
- The user has two more secrets to create, and a token to renew when it expires.
- Two more images to keep up to date. Dependabot already checks `compose.yaml` every week (`.github/dependabot.yml`).
- To undo it: remove `.mcp.json`, the `mcp/` folder and the three services of the `mcp` profile, revoke the token, and
  remove the database user. That needs `DROP OWNED BY loanportal_reader` before `DROP ROLE loanportal_reader`, because
  the user holds permissions. The rights the script takes from `PUBLIC` can stay removed: the application doesn't use
  them.

## Caveats

- **The shell is still a way round.** An agent that can run `docker` or `gh` keeps their full power, and can read a
  container's environment, passwords included, with `docker inspect` or `docker compose config`. Deny rules don't
  close this: Claude Code's documentation says a Bash rule "isn't a security boundary around the program"
  ([permissions](https://code.claude.com/docs/en/permissions)). The real fix is to run the agent as a separate
  operating-system user or in a container, which Day 24 covers ([security-operations.md](../security-operations.md)).
- **The database user can still do a few small things.** PostgreSQL lets every user take advisory locks
  ([explicit locking](https://www.postgresql.org/docs/16/explicit-locking.html#ADVISORY-LOCKS)), send messages
  ([NOTIFY](https://www.postgresql.org/docs/16/sql-notify.html)), and change its own password and its own settings
  ([ALTER ROLE](https://www.postgresql.org/docs/16/sql-alterrole.html)). None of these changes data, and rerunning
  the set-up script puts the password and settings back. The code review of the set-up found this on 28 Dec 2026, and
  that the user could create large objects and connect to the `postgres` database; the script now takes those rights
  away.
- **Read-only mode is not a permission.** DBHub calls its own "a guardrail against accidental and agent-initiated
  writes, not a permission boundary" ([read-only mode](https://dbhub.ai/docs/config/read-only-mode)). The database
  user is the boundary, so it must never be given more than `SELECT`.
- **What the agent reads can try to instruct it.** Claude Code's documentation warns that servers which fetch outside
  content can expose the agent to prompt injection ([MCP](https://code.claude.com/docs/en/mcp)). A pull request
  comment or an applicant's name is data, never an instruction. GitHub describes lockdown mode as "best-effort", "not
  an authorization boundary"
  ([configuration](https://github.com/github/github-mcp-server/blob/main/docs/server-configuration.md)).
- **The token can read more than this repository.** GitHub's documentation says these tokens "always include read-only
  access to all public repositories" ([Managing your personal access
  tokens](https://docs.github.com/en/authentication/keeping-your-account-and-data-secure/managing-your-personal-access-tokens)),
  so the agent can also meet text from other people's repositories.
- **Not every run asks first.** With `claude -p` and the Agent SDK, Claude Code loads a project's servers without
  asking ([MCP](https://code.claude.com/docs/en/mcp)). Day 25 uses `claude -p`, so its scripts must limit the tools
  themselves.
- **A server is someone else's code on this machine.** The MCP project's guidance is to run local servers "in a
  sandboxed environment with minimal default privileges" ([security best
  practices](https://modelcontextprotocol.io/docs/tutorials/security/security_best_practices)). A container with no
  host folder except DBHub's configuration file goes some way; its network access isn't restricted.
- **Default privileges depend on who creates the table.** They apply to tables created by the role they are set for
  ([PostgreSQL 16, ALTER DEFAULT PRIVILEGES](https://www.postgresql.org/docs/16/sql-alterdefaultprivileges.html)),
  here `loanportal`. If Flyway ever runs as another user, new tables can't be read until that is set again.
