# 0009 Other aggregates by ID; lazy JPA relations only inside an aggregate

**Status:** Accepted, 28 Dec 2026, at your request (PR #46). Records a choice made with LP-2 (D-11) and followed by
every entity since, and sets the rule for the relations still to come.

## Context

An aggregate is an entity and the entities it owns, saved and changed together in one transaction and reached only
through its root: an order and its order lines, for example. A loan application is the root of one.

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

None of the three is a part the application owns:
- a reinstated Draft is another application, so another aggregate;
- an audit event must outlive what it names (migration `V3__audit_log.sql` has no foreign key for that reason);
- status changes are written with the application, but only ever inserted (D-11), and the history grows with every
  action, so it is read by its own query (D-18) rather than loaded with the application. It isn't paged yet;
  LP-2's design says to page it once automatic events can make histories long.

Features still to come may add parts an application does own, such as the documents of LP-28.

## Options considered

1. **JPA relations everywhere, loaded lazily,** with a fetch join or an entity graph wherever a list needs the
   related rows. Navigation is convenient, but a relation to another aggregate lets one aggregate's transaction
   load and change another, ties modules to one persistence context (against
   [ADR 0001](0001-modular-monolith.md)'s module boundaries), and makes every new list a possible N+1.
2. **Plain ID columns everywhere,** read through repository queries. Nothing loads unless the service asks for it,
   but a part the aggregate owns would need its own repository and its own save and delete code, which cascade
   does for free.
3. **IDs between aggregates; lazy relations inside an aggregate.** A reference to another aggregate is an ID; a part
   the aggregate owns may be a lazy relation from its root, with cascade.
4. **JPA relations, loaded eagerly.** Every read loads everything related, needed or not, and eager relations
   loaded by separate selects are still an N+1.

## Decision

Option 3.

- **Between aggregates, an ID.** An entity holds another aggregate's ID as a plain column, never a JPA relation.
  The service reads the related rows with an explicit repository query, such as
  `findByLoanApplicationIdOrderByIdDesc`. For many applications at once it uses one query on all their IDs, such as
  a derived query with the `In` keyword
  ([Spring Data JPA query methods](https://docs.spring.io/spring-data/jpa/reference/jpa/query-methods.html#jpa.query-methods.query-creation),
  4.2.1, checked 28 Dec 2026), and groups the rows in code, never a query per application. The status history,
  the reinstated-from link and the audit event stay this way.
- **Inside an aggregate, a lazy relation is allowed** for a part the root owns: one that is created, changed and
  deleted only through the root, has no meaning without it, and stays small enough to load with it. It is mapped
  both ways: a lazy `@ManyToOne(fetch = FetchType.LAZY)` on the part, which owns the foreign key, and a
  `@OneToMany(mappedBy = …)` on the root, with the cascade and orphan removal that ownership implies. Hibernate maps
  a one-way `@OneToMany` to a link table, which is "not very efficient when removing child entities", while the
  two-way mapping "is much more efficient because the child entity controls the association" (Hibernate ORM user
  guide,
  [Associations](https://github.com/hibernate/hibernate-orm/blob/main/documentation/src/main/asciidoc/userguide/chapters/domain/associations.adoc),
  checked 28 Dec 2026). The root keeps both sides in step, in the method that adds or removes a part. No other
  aggregate refers to the part directly. A list that needs the parts of many roots loads them with a fetch join or
  an entity graph, in one query. The feature's `design.md` says why the part is owned, in a `D-n`.
- **Either way,** foreign keys stay in the migrations wherever the referenced row must exist, and
  `spring.jpa.open-in-view` stays `false` (`application.properties`), so no query runs outside the service's
  transaction.

## Consequences

- Aggregates stay separate: one can't load or change another through a relation, and a module can be moved out
  without unpicking relations to other modules.
- The insert-only history can't be changed or deleted through cascade.
- An owned part is saved and deleted with its root, through cascade, with no repository of its own.
- There is no navigation between aggregates: code that needs an application's history asks the repository for it,
  and code that needs the application behind a history row loads it by ID.
- Whether a part is owned is a judgement each feature makes and records in its `D-n`.

## Caveats

- **An N+1 can still be written by hand.** A loop that calls a repository once per application is the same N+1 as a
  lazy relation, without Hibernate's help to find it (Hibernate ORM user guide,
  [Fetching](https://github.com/hibernate/hibernate-orm/blob/main/documentation/src/main/asciidoc/userguide/chapters/fetching/Fetching.adoc)).
  Review a new list or export for a query inside a loop; the adapted SQL practice in `docs/learning-plan.md`
  ("After this plan") shows the pattern and its fix.
- **An owned part brings the lazy-loading N+1 back.** Touching the parts of each root in a list runs one query per
  root, the pattern the same chapter describes; a list over an aggregate with parts needs a fetch join or an entity
  graph, and a test that counts the queries.
- **A to-one relation is eager unless it says otherwise.** The fetching chapter on Hibernate's main branch says the
  default for `@ManyToOne` and `@OneToOne` resolves "initially" to `EAGER`
  ([Fetching](https://github.com/hibernate/hibernate-orm/blob/main/documentation/src/main/asciidoc/userguide/chapters/fetching/Fetching.adoc),
  checked 28 Dec 2026), so the part's `@ManyToOne` must name `fetch = FetchType.LAZY`; a review checks it.
- **Nothing in the schema stops a dangling audit ID.** `audit_event.loan_application_id` has no foreign key on
  purpose (`V3__audit_log.sql`), so code that reads it must expect an application that no longer exists.
- **Open-in-view is on by default.** If `spring.jpa.open-in-view=false` were removed, Spring Boot would keep an
  entity manager open for each web request again
  ([Open EntityManager in View](https://docs.spring.io/spring-boot/reference/data/sql.html#data.sql.jpa-and-spring-data.open-entity-manager-in-view)),
  and a lazy relation touched outside the service would run its query silently instead of failing.
