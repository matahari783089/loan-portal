# LP-4 Users and roles, part 1: acceptance criteria

**Status:** Implemented on 23 Dec 2026 (part 1; approved by the user on 22 Dec 2026; Draft → Approved → Implemented). The status applies to all four files
in this folder. Related: [design.md](design.md) · [test-cases.md](test-cases.md) · [code.md](code.md) · backlog item
LP-4 · [ADR 0008](../../adr/0008-sign-in-with-keycloak-tokens.md).

Part 1 of LP-4: who may call each endpoint. Part 2 (Day 8) adds the approval limit, the audit log and the user on
each status change; part 3 (Day 17) the field-level change history.

## User story

As the lender, I want every caller to sign in and to do only what their role allows, so that lending officers,
assessors and managers each do their own part of the work, other systems can read but never change anything, and
nobody who hasn't signed in can see an application.

## Roles

| Role            | Token role name   | May                                                                                    |
|-----------------|-------------------|----------------------------------------------------------------------------------------|
| Lending officer | `LENDING_OFFICER` | Read applications; create and update them; perform the applicant's actions for them    |
| Assessor        | `ASSESSOR`        | Read applications; perform the assessor's actions                                      |
| Manager         | `MANAGER`         | Everything an assessor may do (the approval limit and the audit log come in part 2)    |
| Read-only       | `READ_ONLY`       | For other systems: read the list of applications and one application; never change one |

## Access

Who may call each endpoint. "Public" needs no token. Every endpoint not in this table is refused to everyone.

| Endpoint                                  | Lending officer | Assessor       | Manager        | Read-only |
|-------------------------------------------|-----------------|----------------|----------------|-----------|
| `GET /api/loanApplications`               | yes             | yes            | yes            | yes       |
| `POST /api/loanApplications`              | yes             | no             | no             | no        |
| `GET /api/loanApplications/{id}`          | yes             | yes            | yes            | yes       |
| `PUT /api/loanApplications/{id}`          | yes             | no             | no             | no        |
| `GET /api/loanApplications/{id}/actions`  | yes             | yes            | yes            | no        |
| `POST /api/loanApplications/{id}/actions` | yes, see below  | yes, see below | yes, see below | no        |
| `GET /api/loanApplications/{id}/history`  | yes             | yes            | yes            | no        |
| `GET /api/repaymentEstimates`             | public          | public         | public         | public    |

Each action's role is LP-2's ([acceptance criteria](../LP-2-assessment-workflow/acceptance-criteria.md),
"Actions"), and decides who may perform it:

| LP-2 role | Actions                                                                                                                                                         | May perform it          |
|-----------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------|
| Applicant | `SUBMIT`, `WITHDRAW`, `REINSTATE`                                                                                                                               | Lending officer         |
| Assessor  | `START_ASSESSMENT`, `APPROVE`, `DECLINE`, `SEND_CONTRACT`, `RECORD_SIGNATURE`, `RECORD_CONTRACT_NOT_SIGNED`, `PUT_ON_HOLD`, `RELEASE_HOLD`, `RECORD_SETTLEMENT` | Assessor, Manager       |
| System    | `EXPIRE`                                                                                                                                                        | Nobody (the expiry job) |

## Inputs and validation

| Input                            | Type                                      | Required                         | Rules                                                                                                                                                                                                                                                                                                                                               |
|----------------------------------|-------------------------------------------|----------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Authorization` header           | `Bearer <token>`, a JWT signed with RS256 | Yes, except for public endpoints | Signed by the `loan-portal` realm's current key; `iss` is the realm's address; `aud` includes `loan-portal`; `exp` is present, and `exp` and `nbf` hold, with 60 seconds' allowance, on the application's clock; the `typ` header, if present, is `JWT`. Its size is bounded by the server's request header limit (design, "Security and privacy"). |
| Token claim `realm_access.roles` | list of strings                           | No                               | The four role names above count; any other is ignored.                                                                                                                                                                                                                                                                                              |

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

## Out of scope

- Manager-only approval above $250,000, the audit log of sensitive actions and failed access attempts, and recording
  the signed-in user on each status change: LP-4 part 2 (Day 8).
- The available actions (`GET .../actions`) taking the caller's role into account: today they show what the status
  allows, whoever asks. LP-4 part 2.
- A role check on `LoanApplicationService.act()` itself, or a rule that only `perform` and the expiry job call it:
  today `perform` checks the action's role (D-6) and `act()` has no caller outside the service except tests. LP-4 part 2 (PR #43's review,
  finding 9, the user's decision on 23 Dec 2026).
- Field-level change history: LP-4 part 3 (Day 17).
- A lending officer seeing only their own applications: a later LP-4 part, not yet planned (the user's decision on
  22 Dec 2026: roles only for now).
- Applicants signing in: not planned; lending officers act for them.
- Security events as structured JSON for the SOC ([security-operations.md](../../security-operations.md)): Day 22.
- Rate limiting: not planned in loan-portal (a gateway's job); `architecture.md` is updated to say so.
- Retention periods for personal data: LP-4 part 2, with the audit log, which needs one too.
- Cross-origin requests from the front end (CORS): Day 15.
- Keycloak in production mode, with TLS and its own database: not planned while nothing is deployed.
