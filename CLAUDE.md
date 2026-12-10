# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

loan-portal is a Spring Boot 4 / Java 25 service for submitting and managing loan applications. It is also a
learning project: work follows [docs/learning-plan.md](docs/learning-plan.md), features come from
[docs/backlog.md](docs/backlog.md) (ticket numbers `LP-n`), and the owner keeps a daily
[docs/agent-log.md](docs/agent-log.md).

## Commands

Use the Maven wrapper (`./mvnw`, or `mvnw.cmd` on Windows); there is no separate Maven install.

```shell
./mvnw clean verify                                   # generate code, compile, run all tests (what CI runs)
./mvnw spring-boot:run                                # start on http://localhost:8080 (in-memory H2)
./mvnw test -Dtest=LoanApplicationServiceTest         # one test class
./mvnw test -Dtest=LoanApplicationServiceTest#method  # one test method
./mvnw generate-sources                               # regenerate API code after editing api.yml
```

Docker must be running for `LoanApplicationRepositoryTest` (Testcontainers PostgreSQL) and for the Docker image.
There is no linter or formatter configured; match the existing style (tabs, `this.` on fields).

## Architecture

**Contract-first API.** `src/main/resources/api.yml` is the source of truth. On every build the OpenAPI
Generator writes `com.example.loanportal.api.LoanApplicationsApi` (interface with mappings, `@Valid`,
path constants) and `com.example.loanportal.api.model.*` (request/response models with Bean Validation limits
taken from `api.yml`) into `target/`. Controllers implement the generated interface and carry no mapping
annotations of their own. To change the API: edit `api.yml`, regenerate, then update the controller to match.

**Generated code is never edited or committed.** That covers everything under `target/`, including the
generated API and models and MapStruct's `LoanApplicationMapperImpl`. Change `api.yml` or the mapper interface instead.

**Layers** (package `com.example.loanportal.loan`): `controller` → `service` → `repository`, with `entity`
(JPA), `mapper` (MapStruct, entity → generated response model) and `exception`.
- The service takes generated request models and returns generated response models; entities don't leave the service.
- Business rules live in the service, e.g. only `SUBMITTED` applications may be updated (otherwise 409).
- Errors are RFC 9457 problem details: exceptions extend `ErrorResponseException` with a `ProblemDetail`, and
  `api.yml` maps its `ProblemDetail` schema to Spring's own class rather than generating one.
- Time comes from the injected `Clock` bean (`ClockConfiguration`, UTC); never call `Instant.now()` without it.
  Timestamps are stored as `Instant` and returned as UTC `OffsetDateTime`.

**Tests** come in layers: plain Mockito unit tests (service, controller), `@WebMvcTest` for the web layer,
a mapper test, and a `@DataJpaTest` against Testcontainers PostgreSQL (`ddl-auto=create`, not
`create-drop`; the class Javadoc explains why). Surefire loads Mockito as a `-javaagent` (see `pom.xml`).

## Rules

- Money is `BigDecimal` (entity columns `precision = 12, scale = 2`), never `double` or `float`. Rounding always
  states an explicit `RoundingMode`.
- Commit messages start with a ticket number: `LP-12: Add repayment calculator`.
- Add a short entry to [CHANGELOG.md](CHANGELOG.md) for each version's main changes.
- New features start from acceptance criteria and a spec (`docs/specs/LP-n.md`), then failing tests, then code.
- Never read, print or commit `.env`. Secrets live in environment variables or `.env` (git-ignored);
  `.env.example` lists the names only.
- Don't change tests to make them pass unless the requirement changed; say so if you think a test is wrong.
