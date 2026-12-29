# Architecture

How loan-portal is built, the decisions behind it, and the rules every feature follows. It describes the system as it
is now and marks what is planned. Each feature's own design is in its spec (`docs/specs/LP-n-*/design.md`), which
links back here; significant decisions are recorded as ADRs in [docs/adr/](adr/).

Outline based on arc42, with C4-style diagrams. Keep it current: a feature that changes anything here updates this file
in the same pull request.

## 1. Purpose and quality goals

loan-portal handles loan applications from submission through assessment to a signed contract and a settled loan.
Since 17 Dec 2026 it is also the system other applications read from, without ever writing to it: through its REST
API, an XML export and an event stream.
It is a learning project modelled on a real lending platform: not deployed, and holding synthetic data only (see
[SECURITY.md](../SECURITY.md)).

Quality goals, in priority order:

| Goal                    | What it means here                                                                                                                      |
|-------------------------|-----------------------------------------------------------------------------------------------------------------------------------------|
| Correct money           | Amounts are exact to the cent; rounding is defined in the spec and tested against independently calculated examples.                    |
| Security and privacy    | Applications hold personal and financial data. Only the people who need it see it, and inputs can't be used to attack the service.      |
| Traceability            | Every decision on an application can be explained later: who did what, when, and under which rules.                                     |
| Resilience to providers | A slow or failing third party (valuation, insurer) never blocks or corrupts an application.                                             |
| Changeability           | Features are added one at a time by humans and AI agents, so the code must make the right change easy and the wrong one fail the build. |

## 2. Constraints

- Java 25, Spring Boot 4, Maven; PostgreSQL 16 ([ADR 0003](adr/0003-postgresql.md)).
- Free sandboxes only for third parties; where none exists (credit bureau, insurer), a simulator.
- Synthetic data only: no real customers, documents or licensed benchmark data.

## 3. Context

Who uses the system and what it talks to. Dashed lines are planned.

```mermaid
flowchart LR
    officer([Lending officer])
    assessor([Assessor / Manager])
    lp[loan-portal]
    val[Valuation provider<br/>Domain API]
    lmi[Mortgage insurer<br/>simulated]
    bureau[Credit bureau<br/>simulated]
    cdr[Open Banking<br/>aggregator]
    other[Other systems<br/>read-only]
    kc[Keycloak<br/>sign-in, tokens]
    officer -.->|sign in| kc
    assessor -.->|sign in| kc
    other -.->|client credentials| kc
    lp -.->|signing keys| kc
    officer -.-> lp
    assessor -.-> lp
    lp -.-> val
    lp -.-> lmi
    lp -.-> bureau
    lp -.-> cdr
    other -.-> lp
```

Today only the API exists, and no external system is connected. Since LP-4, people and other systems sign in to
Keycloak and call loan-portal with the token it issues; loan-portal only checks the token
([ADR 0008](adr/0008-sign-in-with-keycloak-tokens.md)). Integrations arrive with their features (LP-6,
LP-21, LP-23, LP-30); other systems read through LP-25, LP-29 and LP-31. [integrations.md](integrations.md) lists
the free test options.

## 4. Building blocks

**Now:** one Spring Boot application, the core, organised by feature:

| Package           | Responsibility                                                                                                                                                                                                                                 |
|-------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `loan`            | Loan applications, their workflow and the financial details an applicant declares (LP-20). Controller, service, mapper, entity, repository, exceptions.                                                                                        |
| `repayment`       | Repayment estimates (LP-3): a pure calculation, nothing stored.                                                                                                                                                                                |
| `validation`      | Constraints shared by features, such as `@MultipleOf`.                                                                                                                                                                                         |
| `audit`           | LP-4 part 2: the insert-only audit log of status changes and refused attempts (`AuditLog`, `audit_event`).                                                                                                                                     |
| `error`           | `ApiExceptionHandler`: problem details naming the invalid field; 409 for a concurrent change.                                                                                                                                                  |
| `api` (generated) | Interfaces and DTOs generated from `api.yml` on every build.                                                                                                                                                                                   |
| root package      | Shared configuration: the `Clock`, scheduling and, since LP-4, security: `SecurityConfiguration`, `CurrentUser`, `UserRole`. Since LP-20, how JSON is read (`JacksonConfiguration`) and the limit on a body's size (`RequestBodyLimitFilter`). |

Features depend on `validation` and the generated `api`, never on each other's internals; a feature that needs
another's data goes through that feature's service.

Beside the application, since LP-4: **Keycloak**, the sign-in server, in its own container. It keeps the users,
roles and clients and issues the tokens; loan-portal holds no passwords. The realm (`keycloak/loan-portal-realm.json`)
is imported at Keycloak's first start, with passwords and secrets from the environment
([ADR 0008](adr/0008-sign-in-with-keycloak-tokens.md)).

**Planned:** the core stays one deployable ([ADR 0001](adr/0001-modular-monolith.md)). Integrations with slow,
callback-driven providers (valuation, Open Banking) become separate services that talk to the core through
ActiveMQ Artemis, with an outbox so a database commit and its message can't disagree. That decision is due in
ADR 0004 (Day 11); synchronous calls (the insurer quote) stay adapters inside the core. Document files go to
S3-compatible object storage, SeaweedFS locally (checked 17 Dec 2026: Apache-2.0, release 4.58 of 14 Dec 2026
([repository](https://github.com/seaweedfs/seaweedfs)); MinIO's [repository](https://github.com/minio/minio) is
archived. Not yet checked: that the AWS SDK for Java works with its S3 API), with their details in PostgreSQL (LP-28);
ADR 0004 records the decision.

```mermaid
flowchart LR
    core[core: loan-portal]
    db[(PostgreSQL)]
    mq{{Artemis}}
    vs[valuation-service]
    core --- db
    core -.-> mq
    mq -.-> vs
```

## 5. Runtime: how a request flows

```
HTTP request
  → security filter chain (LP-4): bearer token checked (signature, issuer, audience, expiry) and the
    caller's roles against the endpoint; no token is a 401 except on the public repayment estimate, a rejected token
    is a 401 on every path, and a role that may not is a 403, all problem details, the rejected token and the 403
    recorded in `audit_event` (LP-4 part 2); a request that fails later is
    forwarded to the error page, which the chain lets through, so it answers 500 rather than 403 or 401; every
    error dispatch (the firewall's 400s too) answers with Spring Boot's error JSON, not yet a problem detail
  → body size filter, last in the security chain (LP-20): a body over `loanportal.max-request-body` is a 413 problem
    detail, so a caller without access gets the 401 or 403 instead
  → generated interface (from api.yml): binding and Bean Validation; invalid input is a 400 problem detail
  → controller (implements the interface, no mappings of its own)
  → service (transaction, business rules, Clock for time; the action's role and the approval limit against the
    caller, LP-4; each status change writes its history row and audit event in the same transaction)
  → repository (JPA) → database
  ← DTO via the MapStruct mapper; entities never leave the service layer
```

Business rule violations are exceptions extending `ErrorResponseException` (for example 409 when an application can't
be changed in its status), so every error is an RFC 9457 problem detail. One `@RestControllerAdvice`,
`error/ApiExceptionHandler`, extends Spring's `ResponseEntityExceptionHandler` to name the invalid parameter or
request body field and the rule it breaks (LP-3 D-7, LP-2), and answers a change that lost a race with another
(`OptimisticLockingFailureException`, from the application's `@Version`) with a 409; everything else is Spring's
default handling.

## 6. Deployment

| Where                             | How                                                                                                                                                                                                                      | Database                                                         |
|-----------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------|
| IDE or `mvnw.cmd spring-boot:run` | one JVM                                                                                                                                                                                                                  | in-memory H2 (default) or PostgreSQL with the `postgres` profile |
| Local containers                  | `compose.yaml`: app, PostgreSQL 16 and, since LP-4, Keycloak 26.8.4 (development mode); ports bound to 127.0.0.1 only. Optional, in the `mcp` profile: two read-only MCP servers for AI agents, with no ports (ADR 0010) | PostgreSQL, data in a named volume                               |
| CI                                | GitHub Actions: `./mvnw -B verify`, Testcontainers PostgreSQL                                                                                                                                                            | throwaway                                                        |
| Cloud                             | planned (AWS)                                                                                                                                                                                                            |                                                                  |

## 7. Cross-cutting concepts

### API

- Contract-first ([ADR 0002](adr/0002-contract-first-api.md)), in OpenAPI 3.0
  ([ADR 0011](adr/0011-openapi-3-0.md)): `api.yml` is changed first; the generated interface
  makes any mismatch a compile error.
- Value rules (ranges, lengths, decimal places) are written in `api.yml`, not in code, so clients see them too.
- Every number and string in a request has an upper bound, so the work one request causes is bounded. A rule's own
  check must not cost more as the value grows (LP-3 D-10).
- A `null` entry in a list and a fraction in a whole-number field are refused with a 400, not dropped or cut (LP-20 D-9,
  D-12).
- Errors are `application/problem+json`.

### Money

`BigDecimal` with an explicit scale and rounding mode, never `double` or `float`; intermediate results at
`MathContext.DECIMAL128`; rounding only where the spec says.

### Security

| Concern          | Now                                                                                                                                                                                                                                                                                                                                                      | Planned                                                                                                                                                                                            |
|------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Authentication   | LP-4 part 1: a bearer token from Keycloak is checked on every endpoint except the repayment estimate. Signing keys are RSA of at least `loanportal.security.min-key-length` bits (2048), checked in the realm file and at each local deployment.                                                                                                         | The app refusing tokens signed by a smaller key, and a key rotation procedure (Day 22). Keycloak in production mode with TLS when deployed ([ADR 0008](adr/0008-sign-in-with-keycloak-tokens.md)). |
| Authorisation    | LP-4: the roles in the token decide each endpoint, and each action's role is checked again in the one method that performs every action; the read-only role can only read; approving an application above `loanportal.approval.manager-limit` (250000.00) needs a Manager; the actions list leaves out what the caller may not perform; tested per role. | A read endpoint for the audit log, when a feature needs one (out of LP-4's scope).                                                                                                                 |
| Input validation | Bean Validation from `api.yml` on every request; bounded inputs.                                                                                                                                                                                                                                                                                         | LP-11: OWASP Top 10 tests.                                                                                                                                                                         |
| Secrets          | Environment variables or a git-ignored `.env`; GitHub secret scanning with push protection.                                                                                                                                                                                                                                                              | A secrets manager in the cloud.                                                                                                                                                                    |
| Transport        | Local only; container ports bound to 127.0.0.1.                                                                                                                                                                                                                                                                                                          | TLS at the load balancer.                                                                                                                                                                          |
| Dependencies     | Dependabot alerts and security updates.                                                                                                                                                                                                                                                                                                                  | LP-11: scanning, SBOM and an AI security review on every pull request.                                                                                                                             |
| Abuse            | A request body over `loanportal.max-request-body` (64 KB) is refused with a 413 on every endpoint, before it is read or after at most one byte past the limit (LP-20 D-13).                                                                                                                                                                              | Rate limiting at a gateway in front of loan-portal; not planned in loan-portal itself (LP-4 spec, out of scope).                                                                                   |

### Personal data and privacy

Loan applications hold personal data (name, email) and, since LP-20, the financial details an applicant declares
(household, employment, income, expenses, debts, assets), the most sensitive data so far; statements and credit reports
come later. The financial details appear only in their own endpoints' answers, never in a log, an error's text or the audit
log. Rules: collect only what a feature needs; never log personal data beyond ids
([security-operations.md](security-operations.md)); send a third party, or another system reading loan-portal, only the
fields it needs (LP-29); delete data from a source when its consent ends (LP-21). Retention periods are decided on
Day 24, with the tamper-proof audit log (LP-4 part 2 keeps audit events with no deletion).

### Logging, audit and time

- Security events, their format and how they are kept tamper-evident: [security-operations.md](security-operations.md).
- Every status change records before, after, who and when, and can be read through
  `GET /api/loanApplications/{id}/history` (LP-2); since LP-4 part 2, each change also names who made it
  (`changedBy`), and the audit log, the insert-only `audit_event` table, records every status change, every 403
  and every rejected token (not requests without one). Nothing in the code reads, changes or deletes an event; a
  status change's event is written in its transaction, a refusal's in one of its own. The database refusing
  changes, and tamper evidence, come on Day 24.
- Time comes from an injected `Clock`, so tests control it. Every stored and returned timestamp is UTC; every date,
  such as today or the day a contract was sent, is taken from the `Clock` in the lender's time zone,
  `loanportal.time-zone` (Australia/Sydney), never from the host's ([ADR 0007](adr/0007-business-time-zone.md)).
  The JVM's default zone is pinned to UTC on every machine, and a test fails if production code bypasses the `Clock`.

### Loan application statuses (LP-2)

Every loan application moves through these statuses by named actions; the rules live in one transition table,
`LoanWorkflow` ([ADR 0005](adr/0005-workflow-as-a-transition-table.md)). Holding, withdrawing, reinstating and the
full rules are in the [LP-2 design, "Status flow"](specs/LP-2-assessment-workflow/design.md#status-flow).

```mermaid
stateDiagram-v2
    direction TB
    state "In assessment" as InAssessment
    state "Credit approved" as CreditApproved
    state "Contract sent" as ContractSent
    state "Contract signed" as ContractSigned
    [*] --> Draft
    Draft --> Submitted: SUBMIT
    Draft --> Expired: EXPIRE, unchanged for 30 days
    Submitted --> InAssessment: START_ASSESSMENT
    InAssessment --> CreditApproved: APPROVE
    InAssessment --> Declined: DECLINE
    CreditApproved --> ContractSent: SEND_CONTRACT
    ContractSent --> ContractSigned: RECORD_SIGNATURE
    ContractSent --> CreditApproved: RECORD_CONTRACT_NOT_SIGNED
    ContractSigned --> Settled: RECORD_SETTLEMENT
    Settled --> [*]
    Declined --> [*]
    Expired --> [*]
```

Not drawn: `PUT_ON_HOLD` from Submitted to Contract signed, and `RELEASE_HOLD` back to the status before the hold;
`WITHDRAW` from any status that isn't final, Draft included, to Withdrawn; `REINSTATE`, which expires a Withdrawn
application that was submitted and makes a new Draft with its details, financial details included; and `EXPIRE` from
Withdrawn after 30 days.
Expired applications are left out of lists. Every status change is recorded with before, after, action, role, reason
and time.

### Scheduled jobs

Background jobs, such as the daily expiry of abandoned applications (LP-2 D-16), use Spring's `@Scheduled`
([ADR 0006](adr/0006-scheduled-jobs-with-spring.md)). Each job selects everything due at or before its cutoff, so the
next run makes up a missed one; hands each row to a service method that checks it again in its own transaction; keeps
its cron (in the lender's time zone, at an hour daylight saving doesn't skip or repeat;
[ADR 0007](adr/0007-business-time-zone.md)) and thresholds in `loanportal.*` properties; and takes the time from the
`Clock`. Once the app runs on more than one instance, add ShedLock, as the ADR says.

### Persistence

JPA with Hibernate. Flyway creates and changes the schema from versioned SQL migrations in
`src/main/resources/db/migration`, on H2 and PostgreSQL alike; a migration that has run is never edited. Hibernate only
validates the entities against the schema at startup (`ddl-auto=validate`). `open-in-view` is off, so no lazy
loading happens outside a transaction. An entity refers to another aggregate by ID, never by a JPA relation, and
related rows are read with an explicit repository query; only a part an aggregate owns may be a lazy relation from
its root ([ADR 0009](adr/0009-entities-reference-by-id.md)). The first such relations are the five lists
`FinancialDetails` owns (LP-20 D-2), itself an aggregate that names its application by ID.

## 8. Decisions

| ADR                                                | Decision                                                                                                          | Status        |
|----------------------------------------------------|-------------------------------------------------------------------------------------------------------------------|---------------|
| [0001](adr/0001-modular-monolith.md)               | Start as a modular monolith; extract a service only where it earns its keep                                       | Accepted      |
| [0002](adr/0002-contract-first-api.md)             | Contract-first API from OpenAPI                                                                                   | Accepted      |
| [0003](adr/0003-postgresql.md)                     | PostgreSQL rather than SQL Server                                                                                 | Accepted      |
| 0004                                               | Integration services and messaging (Artemis, outbox)                                                              | Due on Day 11 |
| [0005](adr/0005-workflow-as-a-transition-table.md) | The loan workflow as one transition table                                                                         | Accepted      |
| [0006](adr/0006-scheduled-jobs-with-spring.md)     | Scheduled jobs with Spring's `@Scheduled`, written to be safe to rerun; ShedLock once there are several instances | Accepted      |
| [0007](adr/0007-business-time-zone.md)             | Business dates and cron schedules in the lender's time zone; times stored and returned in UTC                     | Accepted      |
| [0008](adr/0008-sign-in-with-keycloak-tokens.md)   | Sign-in with tokens from Keycloak; loan-portal checks them as an OAuth2 resource server                           | Accepted      |
| [0009](adr/0009-entities-reference-by-id.md)       | Other aggregates by ID, read through repository queries; lazy JPA relations only to parts an aggregate owns       | Accepted      |
| [0010](adr/0010-read-only-mcp-servers.md)          | AI agents read the local database and GitHub through MCP servers, with logins that can only read                  | Accepted      |
| [0011](adr/0011-openapi-3-0.md)                    | The API contract uses OpenAPI 3.0, because the generator's 3.1 support is beta                                    | Accepted      |

## 9. Risks and technical debt

| Item                                       | Why it matters                                                                                                                                                                 | Plan                                                            |
|--------------------------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------|
| `email` has no maximum length in `api.yml` | Unbounded input, against the rule in 7.                                                                                                                                        | Not in LP-2's spec: needs its own change.                       |
| Generator template override                | Must be compared with the original on every generator upgrade.                                                                                                                 | Checked on each upgrade (LP-3 code.md).                         |
| Responses leave out null fields globally   | A future optional field can't be sent as an explicit null.                                                                                                                     | Revisit if a feature needs it.                                  |
| Rejected tokens fill `audit_event`         | Each one writes a row on the request thread, holding a database connection, and nothing limits how fast they come: a flood fills the table and can use up the connection pool. | Rate limiting at a gateway ("Abuse" in 7); retention on Day 24. |
