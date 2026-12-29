# Changelog

## 0.0.3 – Unreleased
- Financial details (LP-20 part 1): `PUT` and `GET /api/loanApplications/{id}/financialDetails` record and read what the
  applicant declares: household, employment, incomes before tax, living expenses, other loans, credit cards and assets.
  They change only while the application is a Draft, and a reinstated application's new Draft gets a copy. Flyway `V4`
  adds their tables
- **Stricter requests, on every endpoint:** a body over 64 KB is a 413 (`loanportal.max-request-body`), a fraction in a
  whole-number field is a 400, so a `termMonths` of `48.5` is no longer read as 48, and so is a `null` entry in a list
- Build: Spring Boot 4.2.1, openapi-generator 7.29.0 (same generated code), Maven 3.10.3 and Maven Wrapper 3.4.0, from
  Dependabot's updates
- AI agents can read the local database and this repository's pull requests through two MCP servers, DBHub and GitHub's
  own, with logins that can only read (ADR 0010, CHG-37). Optional: they start only when an agent uses them.
  `scripts/new-password.ps1` puts a random password on the clipboard, and `.github/pull_request_template.md` lists
  what each pull request states and checks
- Build: CI fails when a built test case in a spec has no test, or a test names an ID its spec doesn't have
  (`scripts/check-traceability.jsh`, CHG-38). Every ID in a test's name now follows its feature, such as `LP-4 TC-14.1`
- API: `api.yml` moves from OpenAPI 3.1 to 3.0, because the code generator's 3.1 support is beta (ADR 0011). The
  generated code and the API are unchanged
- Architecture: ADR 0009 records that an entity refers to another aggregate by ID, read through repository queries,
  and allows a lazy JPA relation only to a part an aggregate owns; the first are the lists of the financial details (LP-20)
- Build: the GitHub actions move to `actions/checkout@v7`, `actions/setup-java@v6` and `actions/cache@v6`, which run
  on Node.js 24: PR #44's build warned that Node.js 20 is deprecated on GitHub's runners
  ([GitHub changelog](https://github.blog/changelog/2025-09-19-deprecation-of-node-20-on-github-actions-runners/))
  and that setup-java v4 gets no more updates. Dependencies are kept
  supported and close to current: `.github/dependabot.yml` asks for weekly version updates of the actions, the Maven
  dependencies, the Dockerfile's base image and the `compose.yaml` images (PostgreSQL and Keycloak), holding back
  the major versions of `postgres` and `eclipse-temurin`. Claude Code hooks block edits to `.env`, `target/` and
  generated mappers, also when the guard itself fails, and compile after each Java edit within a time limit
  (CHG-29, CHG-34)
- Repayment estimate (LP-3): the acceptance criteria are rewritten in EARS form, with no change to the API, and
  plain JUnit property tests check the monthly repayment on boundary values and 300 seeded random inputs (P-1 to
  P-5)
- Assessment workflow (LP-2): `GET` and `POST /api/loanApplications/{id}/actions` list and perform the actions
  that move an application from Draft through Submitted, In assessment, Credit approved, Contract sent and
  Contract signed to Settled, or to Declined, On hold or Withdrawn. The rules are one transition table
  (ADR 0005), and every status change is recorded with its action, role and reason. A Withdrawn application that
  was submitted can be reinstated as a new Draft
- **Breaking:** `POST /api/loanApplications` now creates a `DRAFT`, not a `SUBMITTED` application, and only a
  Draft can be changed with `PUT`; send the `SUBMIT` action to submit it. `LoanStatus` loses `APPROVED` and
  `REJECTED`, which are now `CREDIT_APPROVED` and `DECLINED`
- A daily job expires applications left unchanged as a Draft or Withdrawn for 30 days, and the list leaves expired
  ones out (`loanportal.expiry.*`). ADR 0006: scheduled jobs use Spring's `@Scheduled` and are safe to rerun
- Flyway `V2`: the status history table, and the application's version, last change time and the application it
  was reinstated from. Approved applications become Credit approved and Rejected ones Declined; each existing
  application gets one `MIGRATED` history row
- A 400 for an invalid request body names the field and the rule it breaks, e.g. `reasonText must be at most 500
  characters`; a change that loses a race with another change to the same application is a 409
- `GET /api/loanApplications/{id}/history` lists an application's status changes, newest first, with the
  action, role, reason, signature evidence and time of each (LP-2 AC-32)
- `GET /api/loanApplications?status=SUBMITTED` lists only the applications in one status, for the assessor's work
  queue (LP-2 AC-34); a status that doesn't exist is a 400 naming `status`, and `EXPIRED` gives an empty list.
  **Changed order:** the list, with or without a status, is now newest first (AC-37); it was oldest first
- **Breaking:** sign-in and roles (LP-4 part 1, ADR 0008): every endpoint except `GET /api/repaymentEstimates` needs
  a bearer token from the `loan-portal` Keycloak realm, checked for signature, issuer, audience, expiry and type;
  without a valid one the answer is 401, and with a role that may not call the endpoint or perform the action, 403.
  The roles are Lending officer, Assessor, Manager and Read-only
- Keycloak 26.8.4 in `compose.yaml` (development mode), with the `loan-portal` realm imported from
  `keycloak/loan-portal-realm.json`: the four roles, test users, the Postman client and a read-only client; passwords
  and the secret come from `.env`. The loan applications Postman collection signs in as `tester`
- Approval limit, who changed it and the audit log (LP-4 part 2): approving an application above
  `loanportal.approval.manager-limit` (default 250000.00) needs the Manager role, otherwise 403 naming the limit;
  the role and the limit are checked in the one method that performs every action. The actions list, and a 409's
  `availableActions`, leave out the actions the caller may not perform. The history's `changedBy` names who made
  each change (left out for the expiry job and for older changes). Flyway `V3`: `changed_by`, and the insert-only
  `audit_event` table, which records every status change, every 403 and every rejected token, and is kept with no
  deletion. An invalid limit stops the app at startup, naming the setting
- `loanportal.security.min-key-length` (2048): the realm file and each local deployment check that the signing keys
  are at least this long (LP-4 AC-13)
- An unhandled error now answers 500 instead of 403 or 401 (LP-4 D-5). Errors the servlet container forwards to
  the error page, such as these 500s and the 400 for a path like `/../`, answer with Spring Boot's error JSON, not
  yet a problem detail
- Dates are in the lender's time zone, `loanportal.time-zone` (default `Australia/Sydney`; ADR 0007, INC-37): a
  signature dated today is accepted at any hour of the Sydney day, and the contract-sent date is the Sydney date.
  Times are still stored and returned in UTC. **Changed schedule:** the expiry job runs at 03:00 Sydney time, not
  02:00 UTC. An unknown zone stops the app at startup, naming the setting. The JVM's default zone is set to UTC, in
  the app and in the tests, whatever the machine's zone
- The architecture rules in `AGENTS.md` are ArchUnit tests (`ArchitectureTest`, ArchUnit 1.5.1), so breaking one
  fails the build: packages by feature then layer, the entity kept inside the service layer, one
  `@RestControllerAdvice`, and controllers that only implement a generated interface
- Every ADR ends with a cited "Caveats" section
- Times are kept in whole microseconds, as the database stores them, so a 201's `createdAt` matches later reads
  (INC-36)
- Flyway database migrations: `V1` creates the `loan_application` table on H2 and PostgreSQL, and Hibernate now only
  validates the schema. Existing local databases are baselined at version 1
- Repayment estimate (LP-3): a 400 for an invalid parameter names it and the rule it breaks, e.g. `amount must be at
  least 0.01`, instead of "Validation failure"
- `scripts/deploy-local.ps1` removes loan-portal containers that compose didn't create, removes orphaned ones, and
  fails unless the app is connected to PostgreSQL
- CI caches the Maven distribution the wrapper downloads, so a network error at Maven Central no longer fails the
  build before it starts
- Architecture documentation: `docs/architecture.md` (context, building blocks, security, data and risks) and the
  first architecture decision records in `docs/adr/` (modular monolith, contract-first API, PostgreSQL)
- `scripts/format-md-tables.jsh` formats Markdown tables the way IntelliJ does
- Local deployment with PostgreSQL: `compose.yaml` (app and PostgreSQL 16), a `postgres` Spring profile, and
  `scripts/deploy-local.ps1`, which builds the jar and the image, starts both containers and smoke-tests the app.
  Without the profile the app still uses in-memory H2
- `.dockerignore`: the image build context holds only the jar
- MIT licence, `SECURITY.md` (private vulnerability reporting) and a "not for production use" note in the README;
  Dependabot alerts and security updates turned on for the repository
- Security fix (LP-3): a repayment estimate with a huge exponent, such as `annualRate=1E999999999`, took minutes of
  CPU before being rejected. `@MultipleOf` now decides in constant time, and the amount has an upper limit of
  $100,000,000.00

## 0.0.2 – 2026-12-11
- Repayment estimate (LP-3, part 1): `GET /api/repaymentEstimates` returns the monthly repayment for an amount,
  annual interest rate and term, using exact decimal arithmetic rounded to cents; invalid input is a 400 problem
  detail. Totals and the final repayment follow in part 2.
- `multipleOf` in `api.yml` is now enforced: the project's `@MultipleOf` constraint is added to generated code through
  a generator template override in `src/main/openapi-templates/`
- Invalid query parameters are a 400 problem detail, not a 500: the generated interfaces no longer carry `@Validated`
  (`useSpringBuiltInValidation`)
- Responses leave out fields that have no value instead of sending `null`
- Specs, agent log and AI incident log under `docs/`; `AGENTS.md` holds the project instructions for any agent

## 0.0.1 – 2026-12-08
- Imported the loan application service from the `demo-local` project and renamed it to `loan-portal`
  (package `com.example.loanportal`)
- Loan application REST API: list, create, get and update at `/api/loanApplications`
- API interface and request/response models generated from `api.yml` (OpenAPI)
- MapStruct mapping; code split into controller, service, mapper and repository packages
- Unit, web layer and PostgreSQL (Testcontainers) tests; GitHub Actions build; Dockerfile; Postman collection
