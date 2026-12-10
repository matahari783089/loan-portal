# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

loan-portal is a Spring Boot 4 / Java 25 service for submitting and managing loan applications, built as a learning
project for agentic development. Features come from `docs/backlog.md`; the day-by-day plan is `docs/learning-plan.md`.

## Rules

- API changes start in `src/main/resources/api.yml`: edit the contract, regenerate, then update the controller,
  service, mapper, tests and the README's API table.
- Never edit generated code (`target/generated-sources/**`, `*MapperImpl`); change `api.yml` or the mapper interface.
- Money is `BigDecimal` with an explicit scale and rounding mode, never `double` or `float`.
- Commit messages start with a ticket number, e.g. `LP-12: Add repayment calculator`.
- Each version gets a `CHANGELOG.md` entry summarising its main changes.
- Never read, print or commit `.env`. Secrets come from environment variables; `.env.example` lists the names.

## Commands

Use the Maven wrapper (`mvnw.cmd` on Windows, `./mvnw` elsewhere); there is no separate Maven install.

```shell
mvnw.cmd clean verify                                       # generate code, compile, run all tests
mvnw.cmd test -Dtest=LoanApplicationServiceTest             # one test class
mvnw.cmd test -Dtest=LoanApplicationServiceTest#methodName  # one test method
mvnw.cmd generate-sources                                   # regenerate the API interface and models from api.yml
mvnw.cmd spring-boot:run                                    # start on http://localhost:8080 with in-memory H2
```

- Docker must be running for `LoanApplicationRepositoryTest`, which starts PostgreSQL 16 with Testcontainers.
- Surefire loads Mockito as a Java agent using the jar path set by `maven-dependency-plugin:properties`; keep both.
- CI (`.github/workflows/build.yml`) runs `./mvnw -B verify` on every push and pull request.

## Pull requests

- Work on a branch, never commit to `main` directly; open a pull request with `gh pr create`.
- Pull request titles start with the ticket number, like commits: `LP-3: Add repayment calculator`.
- The `Build` workflow must pass before merging; check with `gh pr checks`.
- Merge with `gh pr merge --squash`. The remote branch is deleted automatically on merge.


## Architecture

- Contract-first: `openapi-generator-maven-plugin` (`spring` generator, `interfaceOnly`) generates
  `com.example.loanportal.api.LoanApplicationsApi` and the DTOs in `com.example.loanportal.api.model` from `api.yml`
  on every build. The DTOs carry Bean Validation annotations derived from the limits in `api.yml`.
- `LoanApplicationController` implements the generated interface and declares no mappings itself, so a contract
  change it doesn't match is a compile error.
- `LoanApplicationService` owns transactions and business rules: new applications are `SUBMITTED`, and only
  `SUBMITTED` applications can be updated (otherwise 409). Time comes from an injected `Clock`.
- `LoanApplicationMapper` is a MapStruct interface; its implementation is generated at compile time. It converts
  `Instant` to UTC `OffsetDateTime`.
- There are two `LoanStatus` enums, the entity's and the one generated from `api.yml`, mapped by constant name. A new
  status must be added to both.
- The `LoanApplication` entity has no setters (changes go through methods such as `updateDetails()`) and never leaves
  the service layer; the API only sees the generated DTOs.
- Errors are RFC 9457 problem details. Exceptions in `loan/exception` extend `ErrorResponseException`; there is no
  `@ControllerAdvice`. `ProblemDetail` in `api.yml` maps to Spring's class rather than a generated one.
- Packages are by feature, then layer: `com.example.loanportal.loan.{controller,service,mapper,entity,repository,exception}`.

## Tests

- Service and controller: Mockito unit tests.
- Controller with validation and error responses: `@WebMvcTest` with `@MockitoBean`.
- Mapper: plain unit tests.
- Repository: `@DataJpaTest` against Testcontainers PostgreSQL, with `ddl-auto=create` on purpose (see the comment in
  the test).
- Application context: one `@SpringBootTest`.
