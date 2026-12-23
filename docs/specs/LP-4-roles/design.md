# LP-4 Users and roles, part 1: design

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

## API

`api.yml` (D-9):

- `components.securitySchemes.bearerAuth`: `type: http`, `scheme: bearer`, `bearerFormat: JWT`, described as a token
  from the `loan-portal` Keycloak realm.
- A top-level `security: [{bearerAuth: []}]`, so every operation needs a token, and `security: []` on
  `GET /api/repaymentEstimates`, which stays public.
- Every operation that needs a token gets `401` and `403` responses with the existing `ProblemDetail` schema; each
  operation's description names the roles that may call it, from the "Access" table.
- No change to any request or response body. `ActorRole` keeps its meaning: the role an action belongs to.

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

## Status flow

No statuses of its own. LP-2's statuses and actions are unchanged; D-6 only decides who may ask for each action.

## Dates and times

No business dates. A token's `exp` and `nbf` are instants (UTC seconds), compared with the instant from the
application's `Clock` (D-2).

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

## Data

No table changes and no migration. Keycloak keeps its own data inside its container in development mode, so a new
container starts from the realm file again (ADR 0008, "Caveats").

## Non-functional

- **Performance:** one signature check per request, in memory, with the key set cached after the first fetch
  (checked in task 6, as is whether it is fetched again when a token names a key the cache doesn't hold, as after
  Keycloak rotates its keys).
- **Availability and resilience:** loan-portal starts without Keycloak (D-2; checked in task 6). While Keycloak is
  down, tokens signed with a cached key are still accepted until they expire; nobody can get a new token.
- **Observability:** no new logs or metrics in part 1 (see "Logging and audit").
