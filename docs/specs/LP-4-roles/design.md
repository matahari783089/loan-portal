# LP-4 Users and roles, parts 1 and 2: design

Each design item names the acceptance criteria it serves. Status: see
[acceptance-criteria.md](acceptance-criteria.md).

## Context and fit

- **Architecture:** [architecture.md](../../architecture.md), "Security", plans LP-4 as "every endpoint requires a
  signed-in user, except an explicit allow list (the repayment estimate)" and roles "checked in the service, tested
  per role". This part does both, with one change: which roles may call an endpoint is checked once, in the security
  filter chain (D-5), and only the action's role, which depends on the request body, is checked in the service (D-6).
  `architecture.md` is updated in this pull request, before the code (the user's request on 22 Dec 2026), in every
  section LP-4 touches: Keycloak in the context diagram (3), as a building block beside the app with the shared
  security classes in the root package (4) and in the local containers (6); the security filter chain as a request's
  first step (5); the Security table, with rate limiting at a gateway, and retention moved to part 2 (7); ADR 0008 in
  the decisions (8); and the risk "No authentication" (9). Each is marked "in progress" until task 7.
- **ADRs:** [ADR 0008](../../adr/0008-sign-in-with-keycloak-tokens.md) (new): tokens from Keycloak, checked by
  loan-portal as an OAuth2 resource server. [ADR 0001](../../adr/0001-modular-monolith.md): the security
  configuration is shared by every feature, so it sits in the root package, like `ClockConfiguration`.
  [ADR 0002](../../adr/0002-contract-first-api.md): the API change starts in `api.yml` (D-9).
  [ADR 0005](../../adr/0005-workflow-as-a-transition-table.md): each action's role stays in `LoanWorkflow`'s table;
  D-6 reads it from there. [ADR 0007](../../adr/0007-business-time-zone.md): token times are instants, compared on
  the application's `Clock` (D-2).
- **Builds on:** LP-2's actions and their roles (D-14). LP-2's `ActorRole` (Applicant, Assessor, System) stays the
  role of the action in the history; the four LP-4 roles are the caller's, a separate thing (D-6).
- **Part 2:** `architecture.md` already plans an audit log of sensitive actions with LP-4 ("Logging, audit and
  time"), and [security-operations.md](../../security-operations.md) an audit table that is insert-only from Day 8,
  with the database refusing changes and hash-chaining on Day 24. Part 2 builds the first half; `architecture.md`
  marks it "in progress" in this pull request, before the code (as for part 1): the Security table's Authorisation
  row and "Logging, audit and time". The audit log is a feature of its own,
  `com.example.loanportal.audit`, by feature then layer, as `ArchitectureTest` checks. No new ADR: the audit table's
  design is security-operations.md's, and the approval limit is a permission, not a status change, so it sits in the
  service beside D-6 rather than in `LoanWorkflow`'s transition table (ADR 0005 is unchanged).

## API

`api.yml` (D-9):

- `components.securitySchemes.bearerAuth`: `type: http`, `scheme: bearer`, `bearerFormat: JWT`, described as a token
  from the `loan-portal` Keycloak realm.
- A top-level `security: [{bearerAuth: []}]`, so every operation needs a token, and `security: []` on
  `GET /api/repaymentEstimates`, which stays public.
- Every operation that needs a token gets `401` and `403` responses with the existing `ProblemDetail` schema; each
  operation's description names the roles that may call it, from the "Access" table.
- No change to any request or response body. `ActorRole` keeps its meaning: the role an action belongs to.

Part 2, `api.yml` first (D-13):

- `StatusChange` gets an optional `changedBy`: `type: string`, `maxLength: 255`, "the username of the signed-in
  caller who made the change; left out for the expiry job and for changes recorded before LP-4 part 2".
- The actions list's description says it lists only the actions the caller's roles may perform (D-14), and `APPROVE`'s
  403 names the approval limit (D-11). No other change: no new endpoint, request field or status.

## Decisions

- **D-1 Bearer tokens only** (AC-1, AC-2). loan-portal is an OAuth2 resource server (Spring Security 7.1.2,
  `spring-boot-starter-security-oauth2-resource-server`, the Boot 4.1.2 name: its POM on Maven Central marks the
  older `spring-boot-starter-oauth2-resource-server` "deprecated in favor of" it). No sessions, no login page and no
  cookies in loan-portal, so CSRF protection is off (it guards cookie-based sessions, which don't exist here); every
  request carries its own token.
- **D-2 Token checks** (AC-2). A token is accepted only when: its RS256 signature matches a key from the realm's key
  set (`jwk-set-uri`; with it the resource server "will not ping the authorization server at startup", [Spring
  Security, OAuth 2.0 Resource Server
  JWT](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html), so the app and its
  tests start without Keycloak; checked in the running app in task 6); `iss` equals the configured issuer; `aud`
  includes `loan-portal`; `exp` is present, and `exp` and `nbf` hold with 60 seconds' allowance, measured on the
  application's `Clock` so tests control it (ADR 0007); and Spring's default checks hold, kept by building the
  validators with `JwtValidators.createDefaultWithValidators`: the `typ` header, if present, is `JWT`, and a
  certificate-bound token (a `cnf` claim) matches the client's certificate (added after the code review on 23 Dec
  2026, with the user's approval). The settings are
  `loanportal.security.issuer` (default `http://localhost:8180/realms/loan-portal`) and
  `loanportal.security.jwk-set-uri` (default the issuer plus `/protocol/openid-connect/certs`), overridden in compose
  where the app reaches Keycloak by its service name. The validators are added in one method that the app and the
  tests both call: the app with Spring's decoder for the realm's key set (`withJwkSetUri`), the tests with one for a
  test key, both RS256 only. So the tests check the same validators the app uses; fetching the key set is checked in
  the running app (task 6).
- **D-3 Roles from the token** (AC-9, AC-10). Roles are read from the `realm_access.roles` claim, where Keycloak puts
  realm roles. Each of the four names becomes the authority `ROLE_<name>`; any other name is ignored, and a token
  without the claim has no roles. A token with several of the four roles has all of them. The four are an enum,
  `UserRole` (`LENDING_OFFICER`, `ASSESSOR`, `MANAGER`, `READ_ONLY`), in the root package with the security
  configuration, so the filter chain, `CurrentUser` and the tests name them one way. It is the caller's role, not
  LP-2's `ActorRole`, which stays the role an action belongs to.
- **D-4 Keycloak setup** (AC-1 to AC-10, through the running app). A `keycloak` service in `compose.yaml`, image
  `quay.io/keycloak/keycloak:26.8.4`, `start-dev --import-realm`, port `127.0.0.1:8180`, hostname fixed to
  `http://localhost:8180` (`KC_HOSTNAME`) so every token has the same issuer, the first admin from
  `KC_BOOTSTRAP_ADMIN_USERNAME` and `KC_BOOTSTRAP_ADMIN_PASSWORD`. The realm file `keycloak/loan-portal-realm.json`
  holds: the realm `loan-portal`; the four realm roles; one test user per staff role (`officer`, `assessor`,
  `manager`), and `tester` with `LENDING_OFFICER` and `ASSESSOR`, so the Postman collection's worked examples, which
  mix the two roles' actions, run with one sign-in (AC-9; the user's choice on 23 Dec 2026); a public client `loan-portal-postman` (authorization code with PKCE) for calls by hand; a confidential
  client `loan-portal-reader` (client credentials) whose service account has only `READ_ONLY`; and an audience
  mapper that puts `loan-portal` in `aud`. Passwords and the client secret are `${...}` placeholders, replaced from
  environment variables at import ("You are able to use placeholders to resolve values from environment variables
  for any realm configuration", [Keycloak, Importing and exporting
  realms](https://www.keycloak.org/server/importExport); checked in task 6; names in `.env.example`); the realm file
  holds no secret. The realm file names its key providers, so the RS256 signing key's size (`keySize`) is written
  in the repository rather than left to Keycloak's default, which is 2048 in 26.8.4 (`keys/Attributes.java`); with
  them the other default providers (RSA-OAEP, HMAC, AES) are named too, since a realm that names any key provider
  gets only those (Keycloak 26.8.4, `DefaultExportImportManager.java:546`).
- **D-10 Minimum key length** (AC-13). The minimum is a setting, not a constant, so it can be raised as RSA keys of
  a size become breakable (the user's request on 23 Dec 2026). One setting, `loanportal.security.min-key-length`
  (bits, default 2048, in `application.properties`), is the minimum every check reads, so raising it is a one-line
  change: a unit test fails if any RSA signing key provider's `keySize` in the realm file is smaller (TC-13.1, on
  every build), and `scripts/deploy-local.ps1` stops if
  any signing key in the running realm's key set is smaller (TC-13.2, at each deployment). Raising the setting
  doesn't replace existing keys: Keycloak keeps signing with them until a larger key is added at a higher priority
  (a key rotation), so the checks then fail until that is done. The app refusing tokens signed by a smaller key is
  not built yet: Day 22, with key rotation (the user's decision on 23 Dec 2026).
- **D-5 Endpoint access in one table** (AC-3 to AC-6, AC-12). `SecurityConfiguration` lists each method and path
  from the "Access" table with its roles, `GET /api/repaymentEstimates` as public, and denies everything else. A
  request that carries a token is checked as in D-2 on every path, the public one included, so a rejected token is a
  401 even there (AC-12). One place to read, and a request is refused before it reaches a controller. The
  controllers stay free of security annotations, as they are of mappings. Error dispatches are let through
  (`dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`): when a request fails after the filter chain let it
  in, or fails inside the chain itself (Keycloak unreachable with no cached keys), the servlet container forwards it
  to Spring Boot's error page, which answers with the real status, 500 (TC-5.4). Without this, the chain checks the error page
  again and answers 403 or 401, as task 6 showed (PR #43's review, finding 4; approved by the user on 23 Dec 2026).
  A request to `/error` itself is still denied (TC-5.5). Every error dispatch, not only a 500 (the firewall's 400 for
  a path such as `/../`, too), answers with Spring Boot's error JSON, not a problem detail: a follow-up.
- **D-6 The action's role in the service** (AC-7, AC-8). `LoanApplicationService.perform` asks `LoanWorkflow` for
  the action's LP-2 role and checks it against the caller's roles before loading the application: Applicant needs
  `LENDING_OFFICER`; Assessor needs `ASSESSOR` or `MANAGER`; System is refused to every caller. A refusal throws
  `ActionNotPermittedException` (403, in `loan.exception`, extending `ErrorResponseException`, handled by
  `ApiExceptionHandler`), naming the action. It is checked before the lookup so a caller who may not perform an
  action learns nothing about whether the application exists. The caller's roles come from a small `CurrentUser`
  component in the root package, reading Spring Security's context, injected so service tests can set them.
- **D-7 Errors as problem details** (AC-1, AC-2, AC-4, AC-6). 401 and 403 from the filter chain are written as
  `application/problem+json`, like every other error. A 401 sends `WWW-Authenticate: Bearer` without a token and
  `WWW-Authenticate: Bearer error="invalid_token"` with a rejected one, and no `error_description`, which could quote
  the reason, such as the expiry time, and tell a caller more than it needs (TC-2.8 checks it; what Spring Security
  7.1.2 sends by default is checked in task 6). The problem detail's `detail` is fixed text: "A valid bearer token is
  needed for this endpoint" for a 401, and "Your role may not use this endpoint" for a 403. The token itself is never echoed or logged.
- **D-8 The expiry job is unchanged** (AC-11). It runs outside any request, calls `expire()`, which has no role
  check, and records the System role as before.
- **D-9 The API contract** (AC-1 to AC-4). `api.yml` declares the bearer scheme, the public endpoint and the 401 and
  403 responses (see "API"), so the contract shows what the code enforces. The generated interfaces don't change
  their method signatures.

Part 2:

- **D-11 The approval limit** (AC-14, AC-15). `loanportal.approval.manager-limit` (default `250000.00`) is bound
  into `LoanPortalProperties` as a `BigDecimal`, validated at startup (greater than zero, at most two decimal places),
  so an invalid value stops the app naming the setting, as `loanportal.time-zone` does. `APPROVE` on an application
  whose `amount` is above it (`amount.compareTo(limit) > 0`, never `equals`) needs the Manager role; otherwise
  `ApprovalLimitException` (403, `loan.exception`, extending `ErrorResponseException`) with the `detail` "Approving
  an application above 250000.00 needs the Manager role", the limit at scale 2 (`setScale(2, RoundingMode.UNNECESSARY)`,
  which can't round, since startup checks at most two places). Exactly the limit is not above it.
  The check needs the amount, so it runs after the lookup; the caller already may read the application, so that
  reveals nothing. The limit applies to `APPROVE` only, the credit decision; later steps such as `SEND_CONTRACT` stay
  the assessor's.
- **D-12 One method performs every action** (AC-14, AC-20; PR #43's review, finding 9). `act()` takes a `Caller`
  (the caller's roles and username; `Caller.SYSTEM` for the expiry job) and checks the action's role (D-6) and the
  limit (D-11) itself, before the transition. `perform` still checks the role before the lookup (D-6), with the same
  method, so a refusal there reveals nothing; `expire()` passes `Caller.SYSTEM`, which only the System role's
  `EXPIRE` permits. No path reaches a transition without both checks.
- **D-13 Who made the change** (AC-16, AC-17). `CurrentUser.username()` reads the token's `preferred_username`, or
  `sub` without it, cut to 255 characters (real Keycloak tokens carry `preferred_username`: task 6's runs printed
  it). Migration V3 adds `changed_by VARCHAR(255)` (nullable) to `loan_status_change`; the service sets it from the
  `Caller` on create and on every action, and the mapper returns it as `changedBy`. Rows from before V3 and the expiry
  job's rows keep it empty. The LP-2 role column is unchanged: a manager's approval is still recorded as Assessor.
- **D-14 Available actions by role** (AC-18). The service leaves out of `LoanWorkflow`'s list every action the
  caller fails the same role and limit checks `act()` uses (D-12), so the list and `perform` can't disagree (P-4).
  An action left out is not listed at all, rather than shown as not available: LP-2's conditions describe the
  application, and who may ask isn't one of them. The 409 for an action the status doesn't allow lists its
  `availableActions` through the same filter, so it never offers an action the caller couldn't perform.
- **D-15 The audit table, insert-only** (AC-19, AC-24). Whether `@Immutable` stops every update, and that the
  entry point can tell a rejected token from a missing one by `OAuth2AuthenticationException`, are tried in the
  running app and the tests before they are relied on (task 15; "To try" in code.md). `audit_event` (see "Data") is written through
  `com.example.loanportal.audit`: the `AuditEvent` entity has no setters and is `@Immutable` (Hibernate never
  issues an update for it); `AuditEventRepository` extends Spring Data's `Repository`, not `CrudRepository`, and
  declares only `save`, so no delete or update method exists; `AuditLog` (the service) has only `record...` methods.
  A test checks the repository declares nothing but `save` (TC-24.1). Nothing reads the table in code; tests read it
  with SQL. The database refusing updates and deletes is Day 24.
- **D-16 Status change events** (AC-19). `LoanApplicationService` records the `STATUS_CHANGE` event through
  `AuditLog` in the same transaction as the history row, on create, on every action and on expiry, so either both are
  stored or neither: if the insert fails, the change rolls back and the request gets a 500.
- **D-17 Refused attempts** (AC-20 to AC-23). `AuditLog.recordRefusal` runs in its own transaction
  (`REQUIRES_NEW`), so the refused request's rollback doesn't remove it, and catches and logs any failure at ERROR
  (event type, method and path only), so the answer is unchanged (AC-23). It is called from three places: the filter
  chain's access-denied handler (a 403 by the "Access" table), its authentication entry point when a token was sent
  and rejected (the exception is an `OAuth2AuthenticationException`; with no token it isn't, and nothing is
  written, AC-22), and `ApiExceptionHandler` for every 403 `ErrorResponseException`, today `ActionNotPermittedException` (AC-8) and
  `ApprovalLimitException` (AC-14), as AC-20 says.
  The reason is the problem detail's fixed `detail` text; the path is kept to 500 characters. Error dispatches (D-5) are
  not audited: the original request was.
- **D-18 Retention** (AC-24). Audit events are kept: there is no deletion code and no scheduled clean-up. Day 24
  decides a period with the tamper-proof log (the user's choice on 23 Dec 2026).

## Status flow

No statuses of its own. LP-2's statuses and actions are unchanged; D-6 only decides who may ask for each action.
Part 2 adds no status either: the approval limit decides who may ask for `APPROVE`, not where it leads.

## Dates and times

No business dates. A token's `exp` and `nbf` are instants (UTC seconds), compared with the instant from the
application's `Clock` (D-2). Part 2: an audit event's `occurred_at` is the instant from the `Clock`, stored in UTC.

## Security and privacy

- **Who may call it:** every endpoint by the roles in the "Access" table; `GET /api/repaymentEstimates` by anyone.
  Read-only callers can't reach any endpoint that changes data, so they can never change anything.
- **Personal data:** Keycloak keeps the test users' names and passwords. loan-portal stores nothing new and never logs
  or stores a token; Spring Security's own debug logging stays off.
- **Input limits and abuse:** a token is bounded by the server's request header limit
  (`server.max-http-request-header-size`; its value is checked in the running app, task 6). A forged or altered
  token fails the signature check; a token for another application fails the audience check; a stolen token works
  until it expires, so the realm file sets a short access token lifetime, 5 minutes. Refusing a wrong action role
  before the lookup avoids revealing which applications exist (D-6). Guessing passwords is Keycloak's to limit (the
  realm file turns on brute-force detection). No rate limit in loan-portal (out of scope).
- **Logging and audit:** nothing new is logged in part 1. Failed access attempts go to the audit log in part 2 and
  to structured security events on Day 22 ([security-operations.md](../../security-operations.md)).
- **Secrets:** the Keycloak admin password, the test users' passwords and the reader's client secret are environment
  variables (`.env`, git-ignored); `.env.example` lists their names.

Part 2:

- **Who may call it:** no new endpoint. Nobody reads the audit log through the API (out of scope); it is read with a
  database tool. The limit and the role check in `act()` only narrow who may approve.
- **Personal data:** the username, a staff member's work identity, is stored in the history and in audit events,
  as LP-2 stores the role. Nothing from the token, no password, no applicant data and no request body goes into an
  audit event; a status change event names the application by id only.
- **Input limits and abuse:** a rejected token writes one small row, and anyone can send a request with a made-up
  token, so a flood fills the table; requests with no token write nothing (AC-22). loan-portal has no rate limit (a
  gateway's job, out of scope); alerts on unusual volumes come with Day 22's security events. Each such row is
  written on the request thread, in a transaction of its own, so a flood also holds database connections (a pool of
  10 by default) and can slow or block signed-in staff: a known risk, for rate limiting at a gateway (not planned in
  loan-portal itself, as above; the code review on 23 Dec 2026). The path is cut to 500 characters and the
  username to 255.
- **Logging and audit:** the audit log is this part. A failed refusal event is logged at ERROR without the token or
  the username (D-17).

## Data

Part 1: no table changes and no migration. Keycloak keeps its own data inside its container in development mode, so a new
container starts from the realm file again (ADR 0008, "Caveats").

Part 2, migration `V3__audit_log.sql`, for H2 and PostgreSQL:

- `loan_status_change.changed_by VARCHAR(255)`, nullable (D-13).
- `audit_event`: `id` (identity), `occurred_at TIMESTAMP(6) WITH TIME ZONE NOT NULL`, `event_type VARCHAR(20) NOT
  NULL` (`STATUS_CHANGE`, `ACCESS_DENIED`, `TOKEN_REJECTED`), `username VARCHAR(255)`, `http_method VARCHAR(10)`,
  `path VARCHAR(500)`, `loan_application_id BIGINT` (no foreign key, so an event outlives what it names),
  `action VARCHAR(30)`, `from_status VARCHAR(20)`, `to_status VARCHAR(20)`, `reason VARCHAR(200)`; an index on
  `occurred_at`.
- Kept with no deletion (D-18).

## Non-functional

- **Performance:** one signature check per request, in memory, with the key set cached after the first fetch
  (checked in task 6, as is whether it is fetched again when a token names a key the cache doesn't hold, as after
  Keycloak rotates its keys).
- **Availability and resilience:** loan-portal starts without Keycloak (D-2; checked in task 6). While Keycloak is
  down, tokens signed with a cached key are still accepted until they expire; nobody can get a new token.
- **Observability:** no new logs or metrics in part 1 (see "Logging and audit").
- **Part 2:** one extra insert per status change, in its transaction; one insert per refused attempt, in a
  transaction of its own (a second database connection for the moment). If the database is down, refusals still
  answer 401 or 403 (AC-23) and the failure is logged at ERROR.
