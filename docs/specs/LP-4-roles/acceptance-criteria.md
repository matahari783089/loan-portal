# LP-4 Users and roles, parts 1 and 2: acceptance criteria

**Status:** Part 1 (AC-1 to AC-13) Implemented on 23 Dec 2026, approved by the user on 22 Dec 2026. Part 2 (AC-14 to
AC-24) Implemented on 23 Dec 2026, approved by the user on 23 Dec 2026: a new feature, part 2 of LP-4, spec first. Draft → Approved → Implemented; each part's status applies to its parts of all four files
in this folder. Related: [design.md](design.md) · [test-cases.md](test-cases.md) · [code.md](code.md) · backlog item
LP-4 · [ADR 0008](../../adr/0008-sign-in-with-keycloak-tokens.md).

Part 1 of LP-4: who may call each endpoint. Part 2 (Day 8) adds the approval limit, the user on each status change,
the available actions by role, and the audit log of sensitive actions; part 3 (Day 17) the field-level change
history. Part 2's scope is the user's choice on 23 Dec 2026: the limit as a setting; failed access attempts as
403s and rejected tokens, not requests without a token; audit events kept with no deletion; no endpoint to read the
audit log yet.

## User story

As the lender, I want every caller to sign in and to do only what their role allows, so that lending officers,
assessors and managers each do their own part of the work, other systems can read but never change anything, and
nobody who hasn't signed in can see an application.

Part 2: as the lender, I want large loans approved only by a manager, each status change to say who made it, and a
record of sensitive actions and refused attempts that can't be changed, so that I can show who did what and spot
someone probing for access.

## Roles

| Role            | Token role name   | May                                                                                                                   |
|-----------------|-------------------|-----------------------------------------------------------------------------------------------------------------------|
| Lending officer | `LENDING_OFFICER` | Read applications; create and update them; perform the applicant's actions for them                                   |
| Assessor        | `ASSESSOR`        | Read applications; perform the assessor's actions                                                                     |
| Manager         | `MANAGER`         | Everything an assessor may do, and approve an application above the approval limit                                    |
| Read-only       | `READ_ONLY`       | For other systems: read the list of applications, one application and its financial details (LP-20); never change any |

## Access

Who may call each endpoint. "Public" needs no token. Every endpoint not in this table is refused to everyone.

| Endpoint                                                  | Lending officer | Assessor       | Manager        | Read-only |
|-----------------------------------------------------------|-----------------|----------------|----------------|-----------|
| `GET /api/loanApplications`                               | yes             | yes            | yes            | yes       |
| `POST /api/loanApplications`                              | yes             | no             | no             | no        |
| `GET /api/loanApplications/{id}`                          | yes             | yes            | yes            | yes       |
| `PUT /api/loanApplications/{id}`                          | yes             | no             | no             | no        |
| `GET /api/loanApplications/{id}/actions`                  | yes             | yes            | yes            | no        |
| `POST /api/loanApplications/{id}/actions`                 | yes, see below  | yes, see below | yes, see below | no        |
| `GET /api/loanApplications/{id}/history`                  | yes             | yes            | yes            | no        |
| `GET /api/loanApplications/{id}/financialDetails` (LP-20) | yes             | yes            | yes            | yes       |
| `PUT /api/loanApplications/{id}/financialDetails` (LP-20) | yes             | no             | no             | no        |
| `GET /api/repaymentEstimates`                             | public          | public         | public         | public    |

Each action's role is LP-2's ([acceptance criteria](../LP-2-assessment-workflow/acceptance-criteria.md),
"Actions"), and decides who may perform it:

| LP-2 role | Actions                                                                                                                                                         | May perform it          |
|-----------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------|
| Applicant | `SUBMIT`, `WITHDRAW`, `REINSTATE`                                                                                                                               | Lending officer         |
| Assessor  | `START_ASSESSMENT`, `APPROVE`, `DECLINE`, `SEND_CONTRACT`, `RECORD_SIGNATURE`, `RECORD_CONTRACT_NOT_SIGNED`, `PUT_ON_HOLD`, `RELEASE_HOLD`, `RECORD_SETTLEMENT` | Assessor, Manager       |
| System    | `EXPIRE`                                                                                                                                                        | Nobody (the expiry job) |

## Inputs and validation

| Input                               | Type                                      | Required                         | Rules                                                                                                                                                                                                                                                                                                                                               |
|-------------------------------------|-------------------------------------------|----------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Authorization` header              | `Bearer <token>`, a JWT signed with RS256 | Yes, except for public endpoints | Signed by the `loan-portal` realm's current key; `iss` is the realm's address; `aud` includes `loan-portal`; `exp` is present, and `exp` and `nbf` hold, with 60 seconds' allowance, on the application's clock; the `typ` header, if present, is `JWT`. Its size is bounded by the server's request header limit (design, "Security and privacy"). |
| Token claim `realm_access.roles`    | list of strings                           | No                               | The four role names above count; any other is ignored.                                                                                                                                                                                                                                                                                              |
| Token claim `preferred_username`    | string                                    | No                               | The caller's username, recorded with each status change and audit event (part 2). Keycloak sends it by default; without it, the token's `sub` is used. At most 255 characters are kept.                                                                                                                                                             |
| `loanportal.approval.manager-limit` | setting, an amount in dollars             | No (default `250000.00`)         | Greater than zero, at most two decimal places; an invalid value stops the app at startup, naming the setting (part 2).                                                                                                                                                                                                                              |

## Acceptance criteria

- **AC-1** If a request to an endpoint that isn't public has no bearer token, then the system shall reject it with 401
  as a problem detail and a `WWW-Authenticate: Bearer` header.
- **AC-2** If a request's bearer token isn't valid (a bad signature, another issuer, an audience without
  `loan-portal`, no `exp`, expired or not yet valid beyond 60 seconds' allowance, or a `typ` header other than
  `JWT`), then the system shall reject it with
  401 as a problem detail and the header `WWW-Authenticate: Bearer error="invalid_token"`, without describing the
  token or which check failed.
- **AC-3** When a request to `GET /api/repaymentEstimates` has no token, the system shall answer it as before (LP-3).
- **AC-4** If a caller with a valid token has none of the roles the "Access" table allows for the endpoint, then the
  system shall reject the request with 403 as a problem detail, without changing anything.
- **AC-5** When a caller with a valid token holds a role the "Access" table allows for the endpoint, the system shall
  handle the request as before.
- **AC-6** If a caller with a valid token requests a method and path that aren't in the "Access" table, then the
  system shall reject the request with 403 as a problem detail, whatever their roles. (Without a token, AC-1
  applies: such a path isn't public.)
- **AC-7** When a lending officer performs an applicant's action (`SUBMIT`, `WITHDRAW`, `REINSTATE`), the system shall
  perform it as LP-2 does, and record its role as Applicant, as before.
- **AC-8** If a caller asks for an action whose LP-2 role their roles don't cover (the second table in "Access"), then
  the system shall reject it with 403 as a problem detail naming the action, before looking up the application, and
  without changing anything.
- **AC-9** While a caller's token carries more than one of the four roles, the system shall allow them whatever any
  one of those roles allows.
- **AC-10** The system shall ignore any role in the token that isn't one of the four.
- **AC-11** The system shall keep expiring applications with the daily job, which runs without a signed-in user, as
  before (LP-2).
- **AC-12** If a request to `GET /api/repaymentEstimates` carries a bearer token that isn't valid, then the system
  shall reject it as AC-2 says, although the endpoint needs no token.
- **AC-13** The system's realm configuration and local deployment shall use only RSA signing keys of at least
  `loanportal.security.min-key-length` bits.

Part 2:

- **AC-14** If a caller without the Manager role asks to `APPROVE` an application whose amount is above
  `loanportal.approval.manager-limit`, then the system shall reject it with 403 as a problem detail naming the limit,
  without changing anything.
- **AC-15** When a caller with the Manager role asks to `APPROVE` an application above the limit, the system shall
  approve it as LP-2 does, recording the Assessor role as before.
- **AC-16** When a signed-in caller creates an application or performs an action, the system shall record their
  username with the status change.
- **AC-17** When an application's status history is read, the system shall return each change's recorded username as
  `changedBy`, and leave it out where none was recorded (the expiry job, or a change recorded before part 2). (Adds a
  field to LP-2 AC-32's history.)
- **AC-18** When the system lists an application's available actions to a caller, whether asked for them or in a
  409 for an action the status doesn't allow, the system shall leave out every action the caller may not perform (AC-8,
  AC-14). (Changes LP-2 AC-22, which lists every action the status allows, whoever
  asks, and LP-2 AC-18's 409; the actions left in are shown as they say.)
- **AC-19** When the system records a status change, the system shall write an audit event of type `STATUS_CHANGE` in
  the same transaction, with the application, the action, the statuses before and after, the username (empty for the expiry
  job) and the time.
- **AC-20** If a signed-in caller is refused with 403, whether by the "Access" table, an action's role (AC-8) or the
  approval limit (AC-14), then the system shall write an audit event of type `ACCESS_DENIED` with the username, the method, the path
  and the reason.
- **AC-21** If a request's bearer token is rejected (AC-2), then the system shall write an audit event of type
  `TOKEN_REJECTED` with the method and the path, and nothing from the token.
- **AC-22** If a request has no bearer token, then the system shall not write an audit event.
- **AC-23** If writing an `ACCESS_DENIED` or `TOKEN_REJECTED` event fails, then the system shall still answer the
  request with the 401 or 403 it would have given (AC-2, AC-4, AC-8, AC-14).
- **AC-24** The system shall never update or delete an audit event.

## Out of scope

- Part 2: an endpoint to read the audit log, and a Manager viewing it (backlog LP-4): not yet planned (the user's
  choice on 23 Dec 2026); read it with a database tool for now.
- Part 2: audit events for requests without a token (AC-22), for data exports (none exist yet; LP-29 adds them with
  their own event), and for detail changes with `PUT` (LP-4 part 3, the field-level history).
- Part 2: the client's IP address or other request details in audit events: Day 22, with structured security events.
- Part 2: the database refusing updates and deletes of `audit_event` (a trigger and an insert-only database user),
  and hash-chaining: Day 24, tamper-proof logs ([security-operations.md](../../security-operations.md)). Part 2
  has no code path that updates or deletes one (AC-24).
- Field-level change history: LP-4 part 3 (Day 17).
- A lending officer seeing only their own applications: a later LP-4 part, not yet planned (the user's decision on
  22 Dec 2026: roles only for now).
- Applicants signing in: postponed until after the MVP ([backlog](../../backlog.md#post-mvp)); until then, lending
  officers act for them.
- Security events as structured JSON for the SOC ([security-operations.md](../../security-operations.md)): Day 22.
- Rate limiting: not planned in loan-portal (a gateway's job); `architecture.md` is updated to say so.
- Retention periods: audit events are kept, with no deletion, until Day 24 decides a period with tamper-proof logs
  (the user's choice on 23 Dec 2026); a period for applications' personal data is decided with it.
- Cross-origin requests from the front end (CORS): Day 15.
- Keycloak in production mode, with TLS and its own database: not planned while nothing is deployed.
