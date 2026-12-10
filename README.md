# loan-portal

A Spring Boot service for submitting and managing loan applications. It is also a learning project:
features are built **agentically with Claude Code**, following the plan in
[docs/learning-plan.md](docs/learning-plan.md).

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

| Method | Path                          | Description                                             | Responses          |
|--------|-------------------------------|---------------------------------------------------------|--------------------|
| GET    | `/api/loanApplications`       | List loan applications                                  | 200                |
| POST   | `/api/loanApplications`       | Submit a loan application                               | 201, 400           |
| GET    | `/api/loanApplications/{id}`  | Get a loan application                                  | 200, 404           |
| PUT    | `/api/loanApplications/{id}`  | Replace the editable fields while it is still SUBMITTED | 200, 400, 404, 409 |

Errors are returned as RFC 9457 problem details (`application/problem+json`).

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

A Postman collection with all requests is in [`postman/`](postman/loan-applications.postman_collection.json).

On Windows PowerShell, `curl` is an alias for a different command. Use `curl.exe`, or:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/loanApplications `
  -ContentType "application/json" `
  -Body '{"applicantName":"Ada King","email":"ada@example.com","amount":25000,"termMonths":48}'
```

## Generated code

Both generators run on every build and write to `target/`, so generated code is never committed.

- **OpenAPI Generator** reads `api.yml` and generates `com.example.loanportal.api.LoanApplicationsApi`
  (the interface the controller implements) and `com.example.loanportal.api.model.*` (request and
  response models with Bean Validation annotations taken from the limits in `api.yml`).
  To change the API, edit `api.yml` first, then update the controller to match the new interface.
- **MapStruct** generates `LoanApplicationMapperImpl` from the `LoanApplicationMapper` interface.

In IntelliJ, if generated classes show as missing, run **Maven → Generate Sources and Update Folders**.

## Run with Docker

```shell
./mvnw clean package -DskipTests     # build the jar
docker build -t loan-portal .        # build the image
docker run -p 8080:8080 loan-portal  # start on http://localhost:8080
```

## Conventions

- Commit messages start with a ticket number, for example `LP-12: Add repayment calculator`.
- [CHANGELOG.md](CHANGELOG.md) lists each version with a short summary of its main changes.
- Secrets (API keys, client secrets, GUIDs) live in environment variables or a local `.env` file,
  which is git-ignored. Never commit them.

## Project docs

- [docs/learning-plan.md](docs/learning-plan.md): the day-by-day plan (about 3 hours a day)
- [docs/backlog.md](docs/backlog.md): features to build, written as business requirements
- [docs/integrations.md](docs/integrations.md): free sandbox APIs for ABN, e-signature, valuation and title services
- [docs/security-operations.md](docs/security-operations.md): what a SOC (and an agentic SOC) needs from this application, and the security events it logs
