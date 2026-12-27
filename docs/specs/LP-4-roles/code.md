# LP-4 Users and roles, parts 1 and 2: code

Status: see [acceptance-criteria.md](acceptance-criteria.md).

## Tasks

Each small enough for one agent session, started with this spec and the task. Tests come before code; the
`test-writer` subagent writes them from this spec, and the user runs them in IntelliJ.

Before any code, at the user's request on 22 Dec 2026: `docs/architecture.md` shows LP-4 as in progress, in each
section it touches: Keycloak in the context diagram (3), as a building block beside the app (4) and in the local
containers (6); the security filter chain as a request's first step (5); the Security table, with rate limiting at a
gateway (7); ADR 0008, Proposed, in the decisions (8); the risk "No authentication" (9); and retention moved to part 2.
The same day the user approved two changes to the design after the spec's approval: the enum `UserRole` in D-3, and
in D-2 that one method adds the validators to the app's decoder and the tests' (task 4).
On 23 Dec 2026 the user approved AC-13 with D-10 and TC-13.1 and TC-13.2 (a configurable minimum key length), the
D-5 change letting error dispatches through (PR #43's review, finding 4) with TC-5.4, and `tester` in D-4.

- [x] 1. `api.yml`: the bearer security scheme, `security: []` on `GET /api/repaymentEstimates`, and `401` and `403`
  responses with each operation's roles (D-9); regenerate. README API table: a column for the roles. Done 22 Dec
  2026: `mvnw.cmd -q test-compile` passed with no controller changed, and the generator added no security code.
- [x] 2. `pom.xml`: `spring-boot-starter-security-oauth2-resource-server` (D-1), and `spring-boot-starter-security-test`
  (4.1.2 is on Maven Central, checked 22 Dec 2026) in test scope. A compile skeleton: `SecurityConfiguration` (root
  package) with the filter chain, the decoder and the role converter as methods that throw; `UserRole` (D-3);
  `CurrentUser`; `ActionNotPermittedException` (D-1 to D-7).
  Done 22 Dec 2026, with two changes: the filter chain lets every request through rather than throwing, so the
  existing tests run until task 4, and the three controller tests import `SecurityConfiguration`, without which
  Spring Security's default answers 401. The user's run: 2116 tests, no failures.
- [x] 3. `test-writer`: TC-1.1 to TC-6.1, TC-10.1, TC-10.2, TC-12.1 and P-1 (`@WebMvcTest` with the security
  configuration imported, and plain tests of the decoder and converter); they fail against the skeleton.
  Done 22 Dec 2026: 24 tests in `SecurityConfigurationTest`, `EndpointAccessTest` and `EndpointAccessPropertiesTest`,
  with tokens signed by a key generated in the test (`TestTokens`, `TestSecurityConfiguration`); the three controller
  tests sign in as a lending officer. The user's run: 2148 tests, 20 failing as predicted and the 4 for allowed roles
  and the public estimate passing. Task 4 adds the one method that builds the decoder (D-2), and the tests use it.
- [x] 4. `SecurityConfiguration`: the "Access" table, public and denied-by-default paths, the decoder with its
  validators on the `Clock`, the role converter, and 401 and 403 as problem details (D-1 to D-5, D-7). The
  validators are added in one method (D-2); `TestTokens.decoder()` calls it with a decoder for the test key instead
  of adding its own, and no expected value changes.
  Done 22 Dec 2026: `decoder(keys, issuer, clock)` gives a decoder the checks of `tokenValidator`
  (`JwtTimestampValidator.setClock` checked in the 7.1.2 jar); the app passes Spring's
  `NimbusJwtDecoder.withJwkSetUri(...)` with RS256, the decoder D-2's quote is about, and the tests
  `withPublicKey(testKey)` with RS256. Settings `loanportal.security.issuer` and `.jwk-set-uri` in
  `application.properties`. The user's run of this code: 2148 tests, no failures. Left for task 6, in the running
  app: that the key set isn't fetched at startup, and the 401 and 403 headers and bodies as Spring Security sends
  them there.
- [x] 5. `test-writer`: TC-7.1 to TC-9.1, TC-11.1 and P-2 (Mockito service tests, except TC-8.3, a
  `@WebMvcTest` of the 403 problem detail); then the action role check in
  `LoanApplicationService.perform` with `CurrentUser` and `ActionNotPermittedException`, handled by
  `ApiExceptionHandler` (D-6, D-8). TC-7.2 (`WITHDRAW`) and TC-7.3 (`REINSTATE`) were added with the user's
  approval on 23 Dec 2026, so each of AC-7's actions has a test where it succeeds. The tests against the skeleton,
  in the user's run: 2349 tests, 67 failing, as predicted (TC-7.1 to TC-9.1 and P-2's 60 refused cases). The
  user's run of the code: 2349 tests, no failures.

Split at the user's request on 23 Dec 2026, to keep each pull request reviewable: tasks 1 to 5, with task 8's
review of them, are PR #43; tasks 6 and 7 come in the next pull request, with their own review. Until it merges,
`main` checks tokens but has no Keycloak to get them from, so only the repayment estimate can be called by hand;
the tests make their own tokens.

- [x] 6. Keycloak: the `keycloak` service in `compose.yaml`, `keycloak/loan-portal-realm.json`, the new names in
  `.env.example`, `scripts/deploy-local.ps1`, and the Postman collections signing in through `loan-portal-postman`
  (D-4). Try in the running app, as evidence for the notes below: a token from Keycloak for each test user is
  accepted with the right roles, the reader's token gets only `READ_ONLY`, the issuer matches inside compose, the
  app starts while Keycloak is down, the realm's `${...}` placeholders are filled from the environment, the key
  set is fetched once and cached, a new signing key in Keycloak is picked up without a restart, a public endpoint
  with a rejected token answers 401 (AC-12), the `WWW-Authenticate` header Spring Security sends by default for an
  expired token, a token signed with a cached key still accepted while Keycloak is stopped, and the request header
  limit's value. Task 1 confirms that regenerating from the new `api.yml` leaves the generated method signatures
  unchanged (D-9): the code compiles without changing a controller.
  In the running app on 23 Dec 2026 (compose, Keycloak 26.8.4; tokens from Keycloak through the authorization code
  flow with PKCE, as Postman signs in, and client credentials for the reader):
  - Each test user's token is RS256, `typ` `JWT`, `iss` `http://localhost:8180/realms/loan-portal`, `aud`
    `loan-portal`, 300 seconds, with exactly the user's roles; the reader's has only `READ_ONLY`. The sign-ins
    worked with the passwords from `.env`, so the `${...}` placeholders are filled.
  - The Access table held for each: the officer created (201) and submitted, and was refused `START_ASSESSMENT`
    (403, "Your role may not perform START_ASSESSMENT"); the assessor was refused a create (403) and started the
    assessment; the manager approved; `tester` did both roles' actions; the reader read the list and an application
    (200) and was refused the actions list and a create (403). The history keeps the LP-2 role (Applicant,
    Assessor). So the issuer matches inside compose.
  - No token: 401 with `WWW-Authenticate: Bearer`. A bad token on the public estimate: 401 with
    `Bearer error="invalid_token"` (AC-12). A token 65 seconds past `exp`: 401, `Bearer error="invalid_token"`, no
    `error_description`, and nothing about the expiry in the header or body.
  - Keycloak stopped: a token is still accepted (the key set is cached). The app restarted while Keycloak was down:
    it starts and the estimate answers 200. Keycloak back: tokens work again without an app restart. A new RS256
    key added in Keycloak (priority 200): the next token has a new `kid` and is accepted without a restart.
    Whether the key set is fetched only once wasn't shown.
  - The request header limit is Spring Boot's default: a 7000-byte header gave 200, a 9000-byte one 400.
  - The realm file's four key providers are the only ones after import; the signing key is 2048 bits, and the
    deployment's check (TC-13.2) passes at 2048 and stops, naming the key, at a minimum of 4096.
  - Finding 4: with PostgreSQL stopped, a valid token got 403 "Your role may not use this endpoint"; with Keycloak
    down and no cached keys, 401; both with `instance` `/error`. With error dispatches let through (D-5, approved),
    both are 500, the no-token and bad-token cases stay 401, and `GET /error` itself is still 401. `@WebMvcTest` doesn't run
    the container's error forwarding, so TC-5.4 (in `LoanPortalApplicationTests`, the one `@SpringBootTest`) runs the app on a real Tomcat: with the D-5
    line taken out it failed (the user's run: 2356 tests, 1 failing), and with it back it passed (2356 tests, 0
    failing).
  - Postman: the user re-imported the loan applications collection, got a token as `tester` through its
    Authorization tab (OAuth 2.0, authorization code with PKCE, `loan-portal-postman`), and the whole collection
    passed. A run without a token first failed 141 of 144, as it should.
- [x] 7. `docs/architecture.md`: the LP-4 parts marked "in progress" become what is built, and the risk "No
  authentication" is closed, with the two new cross-cutting rules: the minimum key length (D-10) and error
  dispatches let through (D-5). The README's "Keycloak isn't in `compose.yaml` yet" goes. ADR 0008 to Accepted, `CHANGELOG.md`, README (how to sign in), and this spec's status
  to Implemented.
- [x] 8. Review: the `code-reviewer` subagent, then the user; fix what they find. Once for PR #43 (tasks 1 to 5),
  once for the pull request with tasks 6 and 7. PR #43's review by `code-reviewer` (23 Dec 2026, 9 findings, posted
  on the pull request): fixed with the user's approval were the lost default `typ` check and a missing `exp`
  accepted (D-2, TC-2.9, TC-2.10), no test from a signed token to the roles (TC-10.3, TC-10.4), the 401 and 403
  problem details and header not pinned, TC-11.1 not running the job, and two docs describing Keycloak as set up.
  The error dispatch (finding 4) stays for task 6; `act()` being public without a role check (finding 9) moves to
  LP-4 part 2. Before the code fixes, in the user's run: 2354 tests, TC-2.9 and TC-2.10 failing;
  with them: 2354 tests, no failures. To match, with the user's approval: AC-2 and its Inputs row name a missing
  `exp` and a `typ` other than `JWT`, TC-1.1 expects `WWW-Authenticate` to be exactly `Bearer`, and D-7 gives the
  exact `detail` texts. INC-40 records the lost checks.
  PR #44's review by `code-reviewer` (23 Dec 2026, 6 findings, posted on the pull request), all fixed with the
  user's approval. No behaviour changes: the code already did what the spec says; the spec's tests were too weak, so
  TC-5.5 is new and TC-13.1 wider, with D-10 to match, and the docs described less than the code does: TC-5.4 also checks that the error body hides the exception; TC-5.5 (new) pins that `GET /error`
  itself is still denied; the docs say every error dispatch, the firewall's 400s too, answers with Boot's error
  JSON; `deploy-local.ps1` counts the modulus in exact bits after any leading zero bytes (checked in Windows
  PowerShell 5.1: the real key 2048, `2^2040+1` 2041, a 2048-bit modulus with a leading zero byte 2048, a 4096-bit
  one 4096); TC-13.1 checks every RSA signing key provider; `architecture.md` lists read-only as enforced now.
  In the user's run: 2358 tests, no failures.

Part 2 (Day 8), one pull request on `lp-4-day-8`:

- [x] 9. `api.yml`: `StatusChange.changedBy` and the descriptions of the actions list and `APPROVE`'s 403 (D-13,
  D-14, D-11); regenerate. The generated method signatures don't change (D-9).
- [x] 10. Skeleton so the tests compile: V3, `Caller`, `CurrentUser.username()`, `ApprovalLimitException`, the
  setting, and the `audit` types, with the methods that matter throwing `UnsupportedOperationException`. The
  `AuditEvent` entity and its `save`-only repository are written in full here, since they hold data and no rule:
  the tests need their factories and getters to compile and to assert what was stored. `AuditLog`'s methods,
  `username()` and `act()`'s checks are what throw or wait for tasks 12 and 13.
- [x] 11. `test-writer`: TC-14.1 to TC-24.1, P-3 and P-4, failing on their assertions; the user runs them. LP-2's
  tests of the actions list (TC-22.1 to TC-22.3, P-5) get a caller whose roles cover every action, so their
  expected values don't change. Approved by the user on 23 Dec 2026: TC-18.2 asks for `SEND_CONTRACT` (an
  assessor's `SUBMIT` is a 403 before any 409), and TC-14.1's HTTP test doesn't check `type`, which the spec doesn't
  ask for and an `ErrorResponseException`'s body leaves out.
- [x] 12. The `audit` feature: `AuditEvent`, `AuditEventRepository` (only `save`),
  `AuditLog` (D-15, "Data").
- [x] 13. The service: `Caller`, the role and limit checks in `act()`, `loanportal.approval.manager-limit` and
  `ApprovalLimitException`, `changedBy`, the actions list by role, and the `STATUS_CHANGE` events (D-11 to D-14,
  D-16).
- [x] 14. The refusal events: the filter chain's access-denied handler and entry point, and `ApiExceptionHandler`
  (D-17).
- [x] 15. In the running app: W-14 to W-20 against Keycloak's users; `audit_event` read with a database tool shows
  only inserts; and the two claims under "To try". Done on 23 Dec 2026 on PostgreSQL (the log showed
  `jdbc:postgresql` and Flyway's "3 - audit log"), with tokens for `officer`, `assessor` and `manager` from
  Postman: W-14 403 with the limit's detail, still In assessment; W-15 200, history `APPROVE/ASSESSOR/manager`;
  W-16 200; W-17 assessor `DECLINE, PUT_ON_HOLD`, manager `APPROVE, DECLINE, PUT_ON_HOLD`, officer `WITHDRAW`;
  TC-18.2 409 with `["DECLINE","PUT_ON_HOLD"]`; W-18 401 and one `TOKEN_REJECTED` row with no username; W-19
  401 and no row; the "Access" table's 403 and an officer's `APPROVE` each one `ACCESS_DENIED` row; every create
  and action one `STATUS_CHANGE` row; `changed_by` set on new rows, empty on the 215 from before V3. With
  `audit_event` renamed for a moment: an action answered 500 and rolled back (history unchanged, TC-19.2), and a
  refusal still answered 403 and logged "Audit event ACCESS_DENIED for POST /api/loanApplications not recorded" at
  ERROR (TC-23.1). A `REVOKE INSERT` didn't work for this: `loanportal` is the database's superuser. W-20 is left to
  TC-17.1 and TC-19.4: the job runs at 03:00 and needs a Draft unchanged for 30 days.
- [x] 16. `docs/architecture.md` (part 2's "in progress" marks become what is built, the `audit` package row), `CHANGELOG.md`, the README's API
  table (the limit, `changedBy`), and part 2's status to Implemented.
- [x] 17. Review: the `code-reviewer` subagent, posted on the pull request, then the user; fix what they find; build
  and merge. The review on 23 Dec 2026 found 7; the user approved 5 fixes: TC-23.3 tests the refusal's own
  transaction against PostgreSQL, and `AuditLog` lost its branch for a missing transaction manager (web slices get
  a no-op one); D-17 names every 403; the connection-pool risk of a token flood is recorded in "Security and
  privacy", for rate limiting at a gateway, not in loan-portal; the 403's unspecified `managerLimit` property is
  removed; only the `Caller.SYSTEM` object itself may `EXPIRE`. Not changed: an empty `Bearer ` header is a rejected
  token (AC-21), and TC IDs shared across features go to the LP-1 list. The `EXPIRE` test is a regression test under
  the fix rule, named by its AC (AC-11, D-12), with no TC. Not an incident: no request could reach the `equals` gap
  (the endpoint needs a staff role, and `EXPIRE` isn't in `api.yml`). All 4237 tests passed. Merged in PR #45
  (`8326be1`).

## Implementation notes

- Part 2, to try before relying on them (INC-14), in task 15 and the tests: that Hibernate's `@Immutable` on
  `AuditEvent` stops every update (a changed field is not written back), and that Spring Security 7.1.2's bearer
  entry point receives an `OAuth2AuthenticationException` for a rejected token and a different exception when no
  token was sent (D-15, D-17).
  Tried on 23 Dec 2026: a token `x.y.z` wrote a `TOKEN_REJECTED` row and a request with no token wrote none, so the
  entry point tells them apart. TC-24.2 passed with `@Immutable` and failed without it (the stored row said
  `SETTLED` instead of `DRAFT`), so `@Immutable` is what stops the update.

- To try before relying on them (INC-14): the docs read on 22 Dec 2026 were for Spring Security 7.2.1, and this
  project uses 7.1.2. Check that `JwtTimestampValidator` takes the `Clock` (D-2), and read the nested
  `realm_access.roles` claim with a small converter of our own rather than a framework setting that the docs only
  show for other claims (D-3).
- `@WebMvcTest` doesn't pick up `SecurityConfiguration` by itself; import it in the controller tests, which then
  need a role or a token on every request they already make.
- The app's keys come through Spring's `withJwkSetUri`, the path the docs D-2 quotes cover; a Nimbus
  `JWKSourceBuilder`, tried first so the tests could share the key handling too, was dropped because those docs
  don't cover it. The tests share every check but not the key fetching, which task 6 checks in the running app.
- D-2's "overridden in compose" is the key set only: the issuer stays `http://localhost:8180/realms/loan-portal`
  inside compose too, or every token is rejected (ADR 0008, Caveats).
- The filter chain denies every request not in the table, `/error` included, but lets error dispatches through
  (D-5, task 6). Follow-up: every error dispatch's body (a 500, and the firewall's 400s, PR #44's review finding 3) is
  Spring Boot's error JSON, not a problem detail; the database case could
  be answered by a catch-all in `ApiExceptionHandler`, the Keycloak case fails in the filter chain and needs the
  error page itself changed (the user's decision on 23 Dec 2026: a follow-up).
- `ArchitectureTest` (LP-1, PR #42): a class in the root package fits "packages by feature, then layer"; a new
  `security` package would not, without changing that test.
- `ApiExceptionHandler` needs no new method for `ActionNotPermittedException`: it extends
  `ResponseEntityExceptionHandler`, which answers every `ErrorResponseException` with its problem detail (TC-8.3).
  Part 2 adds one, to record the refusal (D-17), while keeping that answer.
- The role check skips a request with no action, which the workflow rejects with a 400 after the lookup, as before.
- No test case covers the System row of the role table: `EXPIRE` isn't an action in `api.yml`, so no caller can ask
  for it through `perform` (noted in `LoanActionPermissionPropertiesTest`).
- `CurrentUser.roles()` has no unit test of its own; it is checked in the running app in task 6, with a token from
  Keycloak for each test user.
