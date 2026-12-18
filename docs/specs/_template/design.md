# LP-n <Feature name>: design

Each design item names the acceptance criteria it serves. Status: see
[acceptance-criteria.md](acceptance-criteria.md).

## Context and fit

<!-- Where the feature sits in docs/architecture.md, and which ADRs apply (docs/adr/). Say whether architecture.md
     changes in this pull request, and whether a decision needs a new ADR (INC-18). -->

## API

<!-- The api.yml change: paths, methods, request and response schemas, error codes. api.yml is changed first, then the
     generated code, then the rest (ADR 0002, INC-31). Write "No API change" if there is none. -->

## Decisions

- **D-1** (AC-1): <decision, and why>.

## Status flow

<!-- For a workflow or anything with statuses: a Mermaid state diagram, and each transition's action and AC (INC-28).
     Otherwise: "No statuses." -->

## Dates and times

<!-- Which dates are business dates, in which time zone (Australia/Sydney for the lender), and which are instants
     stored in UTC (INC-37). Otherwise: "No dates." -->

## Security and privacy

- **Who may call it:** <roles, from LP-4>.
- **Personal data:** <what is stored or shown, and where it must not appear, such as logs>.
- **Input limits and abuse:** <bounds, cost per request, what an attacker could do>.
- **Logging and audit:** <what is logged, at which level, without which fields; what goes to the audit log>.

## Data

<!-- New or changed tables (a Flyway migration; never edit one that has run), what is stored and for how long. -->

## Non-functional

- **Performance:** <queries per request, expected volumes>.
- **Availability and resilience:** <external calls, timeouts, what happens when one fails>.
- **Observability:** <logs, metrics>.
