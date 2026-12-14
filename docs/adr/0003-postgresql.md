# 0003 PostgreSQL rather than SQL Server

**Status:** Accepted, 14 Dec 2026. Records a decision made on 11 Dec 2026.

## Context

The application needs a relational database with transactions, constraints and good Java support. The lending
platform this project is modelled on used Microsoft SQL Server, which is common in Australian banks and lenders.
The project already used PostgreSQL 16 in its Testcontainers tests and its local Docker Compose stack, and runs on
Windows laptops, in GitHub Actions and later on AWS.

## Options considered

1. **SQL Server:** matches previous work experience; free Developer and Express editions exist; the container image is
   large and licensing needs care beyond development.
2. **PostgreSQL:** open source with no licence questions; small container image; first-class in Testcontainers,
   GitHub Actions and AWS (RDS, Aurora); query plans with `EXPLAIN ANALYZE` cover the analysis practice in the plan.
3. **H2 only:** fine for quick runs, but not a production database, and its SQL differs from both.

## Decision

Option 2, PostgreSQL 16, for local containers, tests and any future deployment. H2 stays as the default for a quick
`spring-boot:run` with no Docker. Application code uses JPA and standard SQL, so a move to SQL Server would mostly be
configuration and migration scripts.

## Consequences

- Repository tests run against real PostgreSQL in Testcontainers, so they catch dialect differences that H2 hides.
- H2 and PostgreSQL can behave differently; anything database-specific is tested against PostgreSQL.
- SQL Server experience still applies: standard SQL, indexing and reading query plans carry over.
