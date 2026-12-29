# loan-portal

A Spring Boot service for submitting and managing loan applications. It is also a learning project:
features are built **agentically with Claude Code**, following the plan in
[docs/learning-plan.md](docs/learning-plan.md).

> **Not for production use.** This is a learning project, provided as is under the [MIT License](LICENSE).
> Repayment figures are estimates for illustration only, not financial advice or a loan offer. To report a security
> problem, see [SECURITY.md](SECURITY.md).

The REST API is defined contract-first in [`api.yml`](src/main/resources/api.yml); the API interface
and request/response models are generated from it at build time.

## Requirements

- Java 25
- No separate Maven install: use the Maven wrapper (`./mvnw`, or `mvnw.cmd` on Windows)
- Docker (Docker Desktop or Rancher Desktop) for the Testcontainers tests and the Docker image

## Build, test and run

```shell
./mvnw clean verify          # generate code, compile, run all tests
./mvnw spring-boot:run       # start on http://localhost:8080
```

Data is kept in an in-memory H2 database, so it is lost when the application stops.
The repository tests run against PostgreSQL in Testcontainers.

## API

| Method | Path                                          | Description                                                                                                                           | Responses                              | Roles                                                                                           |
|--------|-----------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------|----------------------------------------|-------------------------------------------------------------------------------------------------|
| GET    | `/api/loanApplications`                       | List loan applications newest first, except Expired ones; `?status=SUBMITTED` lists only that status                                  | 200, 400, 401, 403                     | Lending officer, assessor, manager, read-only                                                   |
| POST   | `/api/loanApplications`                       | Create a loan application as a Draft                                                                                                  | 201, 400, 401, 403, 413                | Lending officer                                                                                 |
| GET    | `/api/loanApplications/{id}`                  | Get a loan application                                                                                                                | 200, 401, 403, 404                     | Lending officer, assessor, manager, read-only                                                   |
| PUT    | `/api/loanApplications/{id}`                  | Replace the details while it is still a Draft                                                                                         | 200, 400, 401, 403, 404, 409, 413      | Lending officer                                                                                 |
| GET    | `/api/loanApplications/{id}/actions`          | List the actions its status allows that the caller may perform, with their conditions                                                 | 200, 401, 403, 404                     | Lending officer, assessor, manager                                                              |
| POST   | `/api/loanApplications/{id}/actions`          | Perform an action, such as `SUBMIT` or `DECLINE`; `REINSTATE` creates a new Draft; `APPROVE` above the approval limit needs a manager | 200, 201, 400, 401, 403, 404, 409, 413 | By the action: the applicant's for a lending officer, the assessor's for an assessor or manager |
| GET    | `/api/loanApplications/{id}/history`          | List every status change, newest first, with its action, role, reason, time and who made it (`changedBy`)                             | 200, 401, 403, 404                     | Lending officer, assessor, manager                                                              |
| GET    | `/api/loanApplications/{id}/financialDetails` | Get the financial details the applicant declared, in any status                                                                       | 200, 401, 403, 404                     | Lending officer, assessor, manager, read-only                                                   |
| PUT    | `/api/loanApplications/{id}/financialDetails` | Record or replace all the financial details while the application is still a Draft                                                    | 200, 201, 400, 401, 403, 404, 409, 413 | Lending officer                                                                                 |
| GET    | `/api/repaymentEstimates`                     | Estimate the monthly repayment for a loan                                                                                             | 200, 400, 401                          | Public                                                                                          |

Every endpoint except the repayment estimate needs a bearer token from Keycloak, and the caller's role decides what
they may do (LP-4, [ADR 0008](docs/adr/0008-sign-in-with-keycloak-tokens.md)); without a valid token the answer
is 401, and with a role that may not, 403. Approving an application above `loanportal.approval.manager-limit`
(250000.00 by default) needs the Manager role. Every status change, every 403 and every rejected token is recorded
in the insert-only `audit_event` table (LP-4 part 2). Errors are returned as RFC 9457 problem details
(`application/problem+json`).

To call the other endpoints by hand, run the app with Keycloak (see "Run with Docker" and "Signing in" below).

Request body (POST and PUT):

```json
{
  "applicantName": "Ada King",
  "email": "ada@example.com",
  "amount": 25000.00,
  "termMonths": 48
}
```

| Field           | Rule                       |
|-----------------|----------------------------|
| `applicantName` | required, 1–100 characters |
| `email`         | required, valid email      |
| `amount`        | required, 1000 – 500000    |
| `termMonths`    | required, 6 – 360          |

Financial details (LP-20): `PUT /api/loanApplications/{id}/financialDetails` records the household, employment, incomes,
living expenses, other loans, credit cards and assets, all together: 201 the first time, 200 when it replaces them.

```json
{
  "household": { "adults": 2, "dependants": 1, "region": "NSW" },
  "employment": "FULL_TIME",
  "incomes": [ { "type": "SALARY", "amount": 3500.00, "frequency": "FORTNIGHTLY" } ],
  "expenses": [ { "type": "GROCERIES", "amount": 280.50, "frequency": "WEEKLY" } ],
  "loans": [ { "type": "CAR_LOAN", "balance": 12000.00, "repayment": 410.35, "frequency": "MONTHLY" } ],
  "creditCards": [ { "limit": 5000.00 } ],
  "assets": [ { "type": "SAVINGS", "value": 18250.75 } ]
}
```

Every list is required, holds at most 20 entries and may be empty. An amount is from 0.01 to 100,000,000.00, with at most
2 decimal places. Incomes are before tax. A reinstated application's new Draft gets a copy of the details.

A request body larger than `loanportal.max-request-body` (`64KB` by default) is a 413 on every endpoint.

Assessment workflow (LP-2): a new application is a Draft, and only a Draft can be changed with `PUT`. Every other
change is an action, posted to `/api/loanApplications/{id}/actions`:

```json
{"action": "DECLINE", "reasonCode": "AFFORDABILITY", "reasonText": "Expenses exceed income"}
```

`GET` on the same path lists the actions the application's status allows, with each one's role, reason codes and
conditions. Repeating an action answers 200 and changes nothing. An action its status doesn't allow is a 409 that
names `currentStatus` and `availableActions`. A change that loses a race with another change to the same
application is also a 409: reload it and try again. `REINSTATE` on a Withdrawn application that was submitted
expires it and answers 201 with a new Draft holding its details; one that was never submitted is a 409.
Statuses, actions and rules are in
[`docs/specs/LP-2-assessment-workflow/`](docs/specs/LP-2-assessment-workflow/acceptance-criteria.md); the state
diagram is in [`docs/architecture.md`](docs/architecture.md).

A daily job expires applications left unchanged as a Draft or Withdrawn, and expired ones are left out of the
list. Its settings, and the lender's time zone, are in `application.properties`:

| Property                  | Default            | Meaning                                                                                                                           |
|---------------------------|--------------------|-----------------------------------------------------------------------------------------------------------------------------------|
| `loanportal.time-zone`    | `Australia/Sydney` | The lender's time zone: of today's date, event dates and the job's cron; times stay UTC. An unknown zone stops the app at startup |
| `loanportal.expiry.cron`  | `0 0 3 * * *`      | When the job runs, in the lender's time zone (Spring cron, six fields from seconds)                                               |
| `loanportal.expiry.after` | `P30D`             | How long an application stays unchanged first (ISO-8601)                                                                          |

Repayment estimate (query parameters; nothing is stored):

```
GET /api/repaymentEstimates?amount=25000&annualRate=6.5&termMonths=48
→ {"amount":25000.00,"annualRate":6.50,"termMonths":48,"monthlyRepayment":592.87}
```

| Parameter    | Rule                                                                     |
|--------------|--------------------------------------------------------------------------|
| `amount`     | required, dollars, more than 0, at most 2 decimal places, no upper limit |
| `annualRate` | required, percent per year, 0 – 25, at most 2 decimal places             |
| `termMonths` | required, 6 – 360                                                        |

An amount too small for the term (the repayment would round to $0.00) is a 400. The spec is in
[`docs/specs/LP-3-repayment-calculator/`](docs/specs/LP-3-repayment-calculator/acceptance-criteria.md).

Postman collections with tests for each endpoint are in `postman/`:
[loan applications](postman/loan-applications.postman_collection.json), whose "Actions" folder follows the LP-2
worked examples W-1 to W-7 and whose "Financial details" folder follows LP-20's, and
[repayment estimates](postman/repayment-estimates.postman_collection.json), named by their LP-3 test case IDs. Both have success and error cases. The loan applications collection signs in as
`tester` (see "Signing in").

On Windows PowerShell, `curl` is an alias for a different command. Use `curl.exe`, or:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/loanApplications `
  -ContentType "application/json" `
  -Body '{"applicantName":"Ada King","email":"ada@example.com","amount":25000,"termMonths":48}'
```

## Generated code

Both generators run on every build and write to `target/`, so generated code is never committed.

- **OpenAPI Generator** reads `api.yml` and generates one interface per tag, such as
  `com.example.loanportal.api.LoanApplicationsApi`, `LoanApplicationActionsApi`, `FinancialDetailsApi` and
  `RepaymentEstimatesApi` (the interfaces the controllers implement), and `com.example.loanportal.api.model.*` (request and response models).
  Parameters and model fields carry Bean Validation annotations taken from the limits in `api.yml`.
  To change the API, edit `api.yml` first, then update the controller to match the new interface.
- `multipleOf` in `api.yml` becomes the project's own `@MultipleOf` constraint (`com.example.loanportal.validation`),
  through an override of one generator template in `src/main/openapi-templates/`. The file's header says what was
  changed; compare it with the original when upgrading the generator.
- **MapStruct** generates each mapper's implementation, such as `LoanApplicationMapperImpl`, from its interface.

In IntelliJ, if generated classes show as missing, run **Maven → Generate Sources and Update Folders**.

## Run with Docker

By default the app uses an in-memory H2 database, which is created at startup and lost when the app stops. That
applies to `spring-boot:run` and to the plain image:

```shell
./mvnw clean package -DskipTests     # build the jar
docker build -t loan-portal .        # build the image
docker run -p 8080:8080 loan-portal  # start on http://localhost:8080, with H2
```

### With PostgreSQL (Docker Compose, e.g. Rancher Desktop)

`compose.yaml` runs the app with PostgreSQL 16, the version the tests use, and Keycloak 26.8.4 for sign-in. The `postgres` Spring profile
(`application-postgres.properties`) points the app at it. The data is kept in a Docker volume between runs.

1. Set `POSTGRES_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD`, the four `LOAN_PORTAL_*_PASSWORD` values and
   `LOAN_PORTAL_READER_SECRET` in `.env` (copy `.env.example`) or in the environment. Choose any values.
2. Build, deploy and smoke-test in one step (Windows PowerShell):

   ```powershell
   .\scripts\deploy-local.ps1             # build with tests, build the image, start, smoke-test
   .\scripts\deploy-local.ps1 -SkipTests  # the same without the tests
   ```

   Without the script: `./mvnw clean package`, then `docker compose up -d --build --wait`. The script also checks
   Keycloak's realm and that its signing keys are at least `loanportal.security.min-key-length` bits.
3. The app is on http://localhost:8080, PostgreSQL on `localhost:5432` (database and user `loanportal`) and Keycloak
   on http://localhost:8180 (its admin console signs in with `KEYCLOAK_ADMIN_USERNAME`, default `admin`).
   If another PostgreSQL already uses port 5432, set `POSTGRES_PORT` (and `APP_PORT` for 8080) in `.env`.

```shell
docker compose logs -f app   # follow the app's log
docker compose down          # stop; the database volume is kept
docker compose down -v       # stop and delete the database
```

To run the app from IntelliJ or Maven against the compose database, start only PostgreSQL
(`docker compose up -d postgres`), set `DB_PASSWORD` to the same password, and use the `postgres` profile:
`./mvnw spring-boot:run -Dspring-boot.run.profiles=postgres`.

### Signing in

Keycloak's `loan-portal` realm has four test users, each with the password set in `.env`: `officer` (Lending
officer), `assessor` (Assessor), `manager` (Manager) and `tester` (Lending officer and Assessor, for the Postman
collection). Other systems use the `loan-portal-reader` client's secret and get only the read-only role. Tokens last
5 minutes.

- **Postman:** open the loan applications collection, its Authorization tab, click Get New Access Token, sign in as
  `tester`, then Use Token.
- **Read-only client** (Windows PowerShell):

  ```powershell
  $token = (Invoke-RestMethod -Method Post -Uri http://localhost:8180/realms/loan-portal/protocol/openid-connect/token `
    -Body @{ grant_type = 'client_credentials'; client_id = 'loan-portal-reader'; client_secret = $env:LOAN_PORTAL_READER_SECRET }).access_token
  Invoke-RestMethod -Uri http://localhost:8080/api/loanApplications -Headers @{ Authorization = "Bearer $token" }
  ```

The realm is imported only when Keycloak first starts. After changing `keycloak/loan-portal-realm.json` or a
password in `.env`, recreate it: `docker compose up -d --force-recreate keycloak`.

Flyway creates the tables from the migrations in `src/main/resources/db/migration` when the app starts. A database
created before Flyway is marked as already at version 1 (a baseline), so only later migrations run on it.

### MCP servers for AI agents

Two optional MCP servers let an AI agent such as Claude Code read the project without being able to change it
([ADR 0010](docs/adr/0010-read-only-mcp-servers.md)). `.mcp.json` names them, and each runs from `compose.yaml` only
while an agent uses it. Only ever connect them to synthetic data: what they return is sent to the AI model's provider.

| Server               | What it reads                                                           | Signs in as                                                | Limits                                                                                |
|----------------------|-------------------------------------------------------------------------|------------------------------------------------------------|---------------------------------------------------------------------------------------|
| `loan-portal-db`     | The compose database: its schema, queries and query plans (DBHub)       | `loanportal_reader`, which can read tables and change none | Read-only mode, 15 seconds and 200 rows a query (`mcp/dbhub.toml`)                    |
| `loan-portal-github` | Repository files, pull requests and workflow runs (GitHub's MCP server) | A fine-grained token with read permissions only            | Read-only mode; tries to leave out text by people without push access (lockdown mode) |

To set them up:

1. Set `POSTGRES_READER_PASSWORD` in `.env` to a password of letters and digits only: compose changes a value that
   contains `$` or `#`. This puts a new one on the clipboard, without showing it:

   ```powershell
   .\scripts\new-password.ps1
   ```

2. With the compose database running and the app deployed once, create the database user. Run this again after
   changing the password (then reconnect the server with `/mcp`), or after `docker compose down -v`:

   ```powershell
   docker compose run --rm db-reader-setup
   ```

3. On GitHub, create a [fine-grained token](https://github.com/settings/personal-access-tokens/new): an expiry date,
   "Only select repositories" with this repository, and the repository permissions Actions, Contents and Pull requests,
   each "Read-only". Put it in `.env` as `GITHUB_MCP_TOKEN`. Such a token can also read every public
   repository on GitHub.
4. Download the two servers' images, about 750 MB, so that their first start is quick:

   ```powershell
   docker compose --profile mcp pull dbhub github-mcp
   ```

5. Restart Claude Code in the project folder and approve the two servers when it asks.

## Conventions

- Commit messages start with a ticket number, for example `LP-12: Add repayment calculator`.
- [CHANGELOG.md](CHANGELOG.md) lists each version with a short summary of its main changes.
- Secrets (API keys, client secrets, GUIDs) live in environment variables or a local `.env` file,
  which is git-ignored. Never commit them.

## Project docs

- [SECURITY.md](SECURITY.md): how to report a vulnerability, and the security settings in place
- [docs/architecture.md](docs/architecture.md): how the system is built, its security and data rules, and its risks
- [docs/adr/](docs/adr/): architecture decision records, one per significant decision
- [docs/learning-plan.md](docs/learning-plan.md): the day-by-day plan (about 3 hours a day)
- [docs/backlog.md](docs/backlog.md): features to build, written as business requirements
- [docs/post-mvp-plan.md](docs/post-mvp-plan.md): the steps planned for features postponed until after the MVP
- [docs/integrations.md](docs/integrations.md): free sandbox APIs for the third-party services
- [docs/security-operations.md](docs/security-operations.md): what a SOC (and an agentic SOC) needs from this application, and the security events it logs
