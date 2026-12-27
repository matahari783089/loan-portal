# 0009 Entities refer to each other by ID, not by JPA relations

**Status:** Accepted, 28 Dec 2026, at your request (PR #46). Records a choice made with LP-2 (D-11) and followed by
every entity since.

## Context

Three entities point at a loan application: a status change (`LoanStatusChange.loanApplicationId`, LP-2 D-11), a
reinstated Draft (`LoanApplication.reinstatedFromId`, LP-2 D-8) and an audit event (`AuditEvent.loanApplicationId`,
LP-4). JPA could map each as a relation (`@ManyToOne`, `@OneToMany`), which Hibernate loads either with the owner
or later, when the code first touches it. Loading later can run one more query per owner, the N+1 pattern: "one
query loads the owners, followed by many separate queries for their associated state" (Hibernate ORM user guide,
[Fetching](https://github.com/hibernate/hibernate-orm/blob/main/documentation/src/main/asciidoc/userguide/chapters/fetching/Fetching.adoc),
checked 28 Dec 2026). Touching a lazy relation after the transaction has ended fails, unless the entity manager
stays open for the whole web request, which Spring Boot does by default for web applications
([Open EntityManager in View](https://docs.spring.io/spring-boot/reference/data/sql.html#data.sql.jpa-and-spring-data.open-entity-manager-in-view),
4.2.0, checked 28 Dec 2026).

The data itself argues against relations: status changes are only ever inserted (D-11), and audit events must
outlive what they name (migration `V3__audit_log.sql` has no foreign key for that reason).

## Options considered

1. **JPA relations, loaded lazily,** with a fetch join or an entity graph wherever a list needs the related rows.
   Navigation is convenient (`application.getHistory()`), but every new list is a possible N+1, cascade settings
   could update or delete history rows, and the entity must not be touched outside its transaction.
2. **A plain ID column, read through a repository query.** The database still enforces the link with a foreign key
   where one belongs. Nothing loads unless the service asks for it, in one query it chooses.
3. **JPA relations, loaded eagerly.** Every read of an application would load its history, needed or not, and
   eager relations loaded by separate selects are still an N+1.

## Decision

Option 2. An entity holds the ID of another entity as a plain column, never a JPA relation. The service reads
related rows with an explicit repository query, such as `findByLoanApplicationIdOrderByIdDesc`. When it needs them
for many applications at once, it uses one query on all their IDs, such as a derived query with the `In` keyword
([Spring Data JPA query methods](https://docs.spring.io/spring-data/jpa/reference/jpa/query-methods.html#jpa.query-methods.query-creation),
4.2.1, checked 28 Dec 2026), and groups the rows in code, never a query per application. Foreign keys stay in the
migrations wherever the referenced row must exist. `spring.jpa.open-in-view` stays `false`
(`application.properties`), so no query runs outside the service's transaction.

## Consequences

- No query runs that the service didn't ask for, and no lazy loading can fail outside a transaction.
- An entity can't change or delete another through cascade: the insert-only history stays insert-only.
- There is no navigation: code that needs an application's history asks the repository for it, and code that needs
  the application behind a history row loads it by ID.
- Moving to option 1 later keeps the same column and foreign key; only the mapping changes.

## Caveats

- **An N+1 can still be written by hand.** A loop that calls a repository once per application is the same N+1 as a
  lazy relation, without Hibernate's help to find it (Hibernate ORM user guide,
  [Fetching](https://github.com/hibernate/hibernate-orm/blob/main/documentation/src/main/asciidoc/userguide/chapters/fetching/Fetching.adoc)).
  Review a new list or export for a query inside a loop; the adapted SQL practice in `docs/learning-plan.md`
  ("After this plan") shows the pattern and its fix.
- **Nothing in the schema stops a dangling audit ID.** `audit_event.loan_application_id` has no foreign key on
  purpose (`V3__audit_log.sql`), so code that reads it must expect an application that no longer exists.
- **Open-in-view is on by default.** If `spring.jpa.open-in-view=false` were removed, Spring Boot would keep an
  entity manager open for each web request again
  ([Open EntityManager in View](https://docs.spring.io/spring-boot/reference/data/sql.html#data.sql.jpa-and-spring-data.open-entity-manager-in-view));
  that wouldn't add any lazy loading while this decision holds, but it would hide it if a relation were added.
