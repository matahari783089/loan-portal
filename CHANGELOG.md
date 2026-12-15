# Changelog

## Unreleased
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
