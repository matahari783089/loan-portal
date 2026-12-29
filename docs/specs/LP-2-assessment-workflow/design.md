# LP-2 Assessment workflow: design

Each design item names the acceptance criteria it serves. Status: see [acceptance-criteria.md](acceptance-criteria.md).

## Context and fit

The workflow belongs to the `loan` feature package of the core application, the modular monolith described in
[docs/architecture.md](../../architecture.md) ([ADR 0001](../../adr/0001-modular-monolith.md)). The new endpoints are
defined in `api.yml` first ([ADR 0002](../../adr/0002-contract-first-api.md)), and the history is stored in
PostgreSQL ([ADR 0003](../../adr/0003-postgresql.md)) through Flyway migrations, added on Day 4 before this feature.
The workflow's shape, one transition table rather than the State pattern or a state machine framework, is
[ADR 0005](../../adr/0005-workflow-as-a-transition-table.md). The expiry job runs on Spring's `@Scheduled`
([ADR 0006](../../adr/0006-scheduled-jobs-with-spring.md)).
`architecture.md` gets a state diagram of the statuses and actions. Later features plug into this workflow rather
than changing it: conditions (LP-23, LP-20, LP-6, LP-4), role and ownership checks (LP-4), and events that replace
the manual actions (LP-8, LP-19). No new service or external system is needed. Reading the history through the API
(D-18) makes it the audit trail that other systems and auditors read, ahead of LP-4's full audit log. The business
time zone (D-20) is a cross-cutting decision, so it gets its own ADR 0007. It changes `architecture.md`'s rule that
every time is UTC, which stays true of stored and returned times, and supersedes the one line of ADR 0006's decision
that runs the cron in UTC; 0006 gets a dated caveat pointing to 0007, as an accepted ADR's decision isn't edited.

## Status flow

The main path, from a new Draft to a settled loan. Settled, Declined and Expired are final; each action's
role is in the "Actions" table in [acceptance-criteria.md](acceptance-criteria.md).

```mermaid
stateDiagram-v2
    direction TB
    state "Draft" as Draft
    state "Submitted" as Submitted
    state "In assessment" as InAssessment
    state "Credit approved" as CreditApproved
    state "Contract sent" as ContractSent
    state "Contract signed" as ContractSigned
    state "Settled" as Settled
    state "Declined" as Declined
    state "Expired" as Expired
    [*] --> Draft: create
    Draft --> Expired: EXPIRE, unchanged for 30 days
    Draft --> Submitted: SUBMIT
    Submitted --> InAssessment: START_ASSESSMENT
    InAssessment --> CreditApproved: APPROVE, every condition met
    InAssessment --> Declined: DECLINE, with a reason
    CreditApproved --> ContractSent: SEND_CONTRACT
    ContractSent --> ContractSigned: RECORD_SIGNATURE, date and reference
    ContractSent --> CreditApproved: RECORD_CONTRACT_NOT_SIGNED, with a reason
    ContractSigned --> Settled: RECORD_SETTLEMENT
    Settled --> [*]
    Declined --> [*]
    Expired --> [*]
```

Holding, withdrawing, reinstating and expiring, which apply across the main path:

```mermaid
stateDiagram-v2
    direction LR
    state "Submitted, In assessment, Credit approved, Contract sent or Contract signed" as Holdable
    state "On hold" as OnHold
    state "Any status that isn't final: Draft to Contract signed, or On hold" as Active
    state "Withdrawn" as Withdrawn
    state "Expired" as Expired
    state "Draft (a new application, with the same details)" as NewDraft
    Holdable --> OnHold: PUT_ON_HOLD (Assessor, reason required)
    OnHold --> Holdable: RELEASE_HOLD (Assessor), back to the status it had
    Active --> Withdrawn: WITHDRAW (Applicant, reason optional)
    Withdrawn --> Expired: REINSTATE (Applicant), if it was submitted
    Withdrawn --> Expired: EXPIRE (System), unchanged for 30 days
    Withdrawn --> NewDraft: REINSTATE also makes a new Draft with its details
    Expired --> [*]
```

- **Cancelling a Draft:** the applicant withdraws it (`WITHDRAW`), like any application that isn't final. It stays
  Withdrawn, with its history, until it expires.
- **Coming back:** an applicant who withdrew a submitted application reinstates it (`REINSTATE`, D-8). That makes a
  new Draft with the same details, and the Withdrawn one expires at once, as it is no longer in use.
- **Abandoned applications:** a Draft or Withdrawn application nobody changes for 30 days expires (D-16). Expired
  applications are left out of lists (D-17) and can't be reinstated.
- **While on hold,** only `RELEASE_HOLD` and `WITHDRAW` are allowed.
- **Repeats:** doing the action that made the latest change again answers 200 and changes nothing (D-4); it isn't
  drawn.
- The same rules as a table: "Actions" in [acceptance-criteria.md](acceptance-criteria.md). `LoanWorkflow` holds them
  as one transition table (D-1).

## Workflow

- **D-1 One transition table** (AC-5 to AC-18, AC-20, AC-22). A `LoanWorkflow` class in `loan.service` holds the
  table in acceptance-criteria.md: for each action, the statuses it may start from, the status it leads to, its role,
  and its reason and evidence rules. Performing an action, listing the available actions and rejecting a disallowed
  action all read this one table, so the rules live in one place. A final status appears in no action's "from" list.
  `EXPIRE` is marked internal: only the expiry job does it (D-16).
- **D-2 Statuses** (AC-1, AC-27). `LoanStatus` gains `DRAFT`, `IN_ASSESSMENT`, `CREDIT_APPROVED`, `CONTRACT_SENT`,
  `CONTRACT_SIGNED`, `ON_HOLD`, `SETTLED`, `DECLINED`, `WITHDRAWN` and `EXPIRED`, keeps `SUBMITTED`, and loses
  `APPROVED` and `REJECTED`. Both enums change, the entity's and the one generated from `api.yml`, mapped by name as
  today. `LoanAction` (with `REINSTATE` and `EXPIRE`), `ActorRole` and `ReasonCode` are new enums beside it, stored
  in the history.
- **D-3 Create and change** (AC-1 to AC-4). Creating saves a `DRAFT` and records its first history entry (from none,
  action `CREATE`, role Applicant). Changing is allowed only for a `DRAFT`, using the existing
  `LoanApplicationNotEditableException` (409). The field rules in `api.yml` don't change. Every field of an
  application is required today, so a Draft is always complete and `SUBMIT` has no extra check; a field added later
  that may be empty in a Draft but is needed to submit becomes a condition of `SUBMIT` (D-6).
- **D-4 Repeats** (AC-19). An action is a repeat when the application's latest history entry was made by the same
  action; a repeat returns 200 with the application unchanged and writes no history (for `REINSTATE`, the Draft it
  made). Repeats are checked before the transition table, so
  `APPROVE` after `APPROVE` is a repeat, while `APPROVE` on a Credit approved application whose contract wasn't
  signed is a 409.
- **D-5 Concurrent actions** (AC-21). The entity gets a `@Version` column. Of two actions read at the same version,
  the second to commit fails with an optimistic locking error, answered as 409 with the detail "The application was
  changed by another action; reload it and try again."
- **D-6 Conditions** (AC-7, AC-8, AC-22). An `ActionCondition` interface: `action()` (the action it guards),
  `name()`, and `evaluate(application)` returning met, or not met with a reason. `LoanWorkflow` collects the
  `ActionCondition` beans per action. Performing an action evaluates all its conditions and fails with 409 listing
  every unmet one; listing the available actions shows them all, met or not. There are none yet; tests use test-only
  conditions.
- **D-7 Holds** (AC-13, AC-14). `PUT_ON_HOLD` is allowed from every active status after Draft. `RELEASE_HOLD` returns
  the application to the "before" status of the history entry that put it on hold. While on hold, only `RELEASE_HOLD`
  and `WITHDRAW` are allowed.
- **D-8 Reinstate** (AC-17, AC-19, AC-30). `REINSTATE` is allowed from Withdrawn and has one built-in condition,
  "submitted before it was withdrawn" (its history has an entry to a status after Draft, so a migrated Submitted
  application counts), so a never-submitted Withdrawn application
  is a 409 naming it (AC-30), and the list of actions shows why. In one transaction it changes the original to
  `EXPIRED`, with a history entry for `REINSTATE`, and creates a new application with the original's details, status
  `DRAFT` and `reinstated_from_id` pointing at the original; the new one's first history entry is `REINSTATE`, from
  none. The answer is 201 with the new Draft and its `Location`; a repeat answers 200 with that Draft. Conditions
  start afresh on the new Draft: nothing is carried over but the details, including the financial details (LP-20 D-11).
- **D-16 Expiry** (AC-28, AC-29). `loan_application` gets `last_changed_at`, set when the application is created,
  when its details change and on every status change. An `ApplicationExpiryJob` in `loan.service` runs daily
  (`@Scheduled`, cron `loanportal.expiry.cron`, default 03:00 in the business time zone, D-20; until 22 Dec 2026,
  02:00 UTC) and finds the Draft and Withdrawn applications
  whose `last_changed_at` is at least `loanportal.expiry.after` (default `P30D`, one setting for both) before now,
  from the `Clock`. It expires each through `LoanWorkflow` with `EXPIRE`, in its own transaction, so one failure
  doesn't stop the others; the transaction checks the application again, so one changed since the search is skipped.
  Why `@Scheduled` rather than Quartz, and when to revisit, is [ADR 0006](../../adr/0006-scheduled-jobs-with-spring.md).
  `EXPIRE` is internal: `options()` doesn't list it, and `api.yml`'s action enum leaves it out, so the API rejects it
  with 400 (AC-29). Not 02:00 Sydney time: that hour is skipped on the night the clocks go forward and comes twice on
  the night they go back, and Spring's `CronExpression` (7.0.10) then skips the run (3 Oct 2027) or runs it twice
  (4 Apr 2027); at 03:00 it runs once each night (checked on 22 Dec 2026 by calling `CronExpression.next` in jshell
  across both nights, in Australia/Sydney). Either would be harmless (ADR 0006), but a missed day is a day late.
- **D-17 Expired out of view** (AC-31). `GET /api/loanApplications` leaves out `EXPIRED` applications;
  `GET /api/loanApplications/{id}` still returns one, for support and audit.

## API

- **D-9 Operations** (AC-5 to AC-26, AC-30).

| Method and path                           | Body                                                                                                                                                                                   | Answers                                                                  |
|-------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------------------------------------------------|
| `POST /api/loanApplications/{id}/actions` | `{"action": "DECLINE", "reasonCode": "AFFORDABILITY", "reasonText": "..."}`, or for a signature `{"action": "RECORD_SIGNATURE", "signedOn": "2026-12-15", "documentReference": "..."}` | 200 `LoanApplicationResponse`; 201 for a reinstated Draft; 400; 404; 409 |
| `GET /api/loanApplications/{id}/actions`  | none                                                                                                                                                                                   | 200 list of `ActionOption`; 404                                          |

  `ActionOption` is `{"action", "role", "available", "reasonCodes": [...], "reasonRequired", "conditions": [{"name",
  "met", "reason"}]}`. `action`, `reasonCode` and `role` are enums in `api.yml`; `reasonText` has `maxLength: 500`,
  `documentReference` `minLength: 1` and `maxLength: 100`, and `signedOn` is a date, so the generated annotations
  reject unknown values and long text (AC-23, AC-24). The rules that depend on the action (which fields it accepts or
  requires, the codes it accepts, text for `OTHER`, the signing date against the contract's sending date) are checked
  in `LoanWorkflow` and answered as 400 naming the field. `LoanApplicationResponse` gains `reinstatedFromId`. The
  action enum in `api.yml` has every action except `EXPIRE` (D-16).
- **D-10 Errors** (AC-3, AC-8, AC-18, AC-21, AC-23, AC-24, AC-26). New business rule exceptions in `loan.exception`,
  each extending `ErrorResponseException`: `ActionNotAllowedException` (409, names the action, the current status and
  the available actions), `ConditionsNotMetException` (409, names each unmet condition and why) and
  `InvalidActionInputException` (400, names the field and the rule). The existing
  `LoanApplicationNotFoundException` gives the 404.
- **D-18 History** (AC-32, AC-33). `GET /api/loanApplications/{id}/history`, under the `LoanApplicationActions` tag:
  the history is the workflow's record, so `LoanApplicationActionsController` implements it and no new controller or
  tag is needed. It answers 200 with an array of `StatusChange`, or 404 through `LoanApplicationNotFoundException`.
  `StatusChange` is `{"fromStatus", "toStatus", "action", "role", "reasonCode", "reasonText", "signedOn",
  "documentReference", "changedAt"}`, with `fromStatus` and the four reason and evidence fields null when empty, and
  `role` named as in `ActionOption`. `action` is a new enum `StatusChangeAction` in `api.yml`: every action in
  `api.yml`'s `LoanAction` plus `CREATE`, `MIGRATED` and `EXPIRE`, the same constants as the entity's
  `StatusChangeAction`. It stays apart from `api.yml`'s `LoanAction`, which requests use: `EXPIRE` must stay rejected
  there (AC-29), and `CREATE` and `MIGRATED` aren't actions. `changedAt` is a UTC date-time, like the application's
  timestamps. Entries are listed newest first, as people read an audit trail, and ordered by `id`, the order they were
  written, not by `changedAt`, which two rows can share (a fixed `Clock` in tests, or two changes within the clock's
  resolution). One application's changes are written one at a time (the `@Version` check), so their ids follow the
  order they happened. The index `loan_status_change_application_idx` on `(loan_application_id, id)`, read
  backwards, already gives that order. The service checks
  that the application exists and reads its rows in one read-only transaction; the mapper converts each row, so the
  entity stays in the service layer. No query parameters: see Non-functional.
- **D-19 The list filtered by status** (AC-34 to AC-37). `GET /api/loanApplications` gets an optional query
  parameter `status`, of the existing `LoanStatus` schema in `api.yml`, so the generated
  `listLoanApplications(LoanStatus status)` takes the API's enum and the controller method changes with it (a compile
  error until it does). Both lists use one repository query, `findInStatuses(statuses)`, a JPQL `@Query` (`where
  a.status in :statuses order by a.id desc`) that replaces the derived `findByStatusNotOrderByIdAsc`, so the two lists
  can't drift apart. Newest first by `id`, the order the applications were created, like the history (D-18), and
  unlike `created_at`, which two rows can share (AC-37). The service, like the API, takes an optional status and
  decides which statuses to ask for: without one, every status except Expired, worked out from the enum so a status
  added later is listed too (D-17); with one, just that status, in the same order. The mapper converts the API's
  `LoanStatus` to the entity's by constant name. For `EXPIRED` the service returns an empty list without querying
  (AC-36): the enum keeps `EXPIRED` because responses use it, so the rule lives in the service.
  A value that isn't a constant of the enum, such as the old `APPROVED` or lower-case `submitted`, is expected to fail
  conversion before the controller method runs and be a 400 (AC-35); TC-35.1 and TC-35.2 confirm it, and whether
  Spring's own detail names `status`. If it doesn't, `ApiExceptionHandler` names it and the allowed values, as it does
  for invalid parameters. One status at a time is what the assessor's work queue (LP-10) needs: Submitted, then In
  assessment; more than one, other filters, paging and a sort parameter are out of scope, though the query already
  takes a set.

## Reasons, evidence and history

- **D-11 History** (AC-25). A `loan_status_change` table: `id`, `loan_application_id`, `from_status` (empty for
  `CREATE` and the new Draft's `REINSTATE`), `to_status`, `action`, `actor_role`, `reason_code`, `reason_text`,
  `signed_on`, `document_reference`, `changed_at`. One row per status change, written in the same transaction as the
  change, never updated or deleted. Time comes from the injected `Clock`.
- **D-12 Reason codes** (AC-9, AC-12, AC-13, AC-16, AC-23, AC-27). `OTHER` always needs text; text is optional for
  the other codes.

| Action                       | Reason   | Codes                                                                                                    |
|------------------------------|----------|----------------------------------------------------------------------------------------------------------|
| `DECLINE`                    | required | `CREDIT_HISTORY`, `AFFORDABILITY`, `SECURITY_VALUE`, `LENDING_POLICY`, `INCOMPLETE_INFORMATION`, `OTHER` |
| `RECORD_CONTRACT_NOT_SIGNED` | required | `BORROWER_DECLINED`, `CONTRACT_EXPIRED`, `OTHER`                                                         |
| `PUT_ON_HOLD`                | required | `FRAUD_REVIEW`, `AWAITING_DOCUMENTS`, `APPLICANT_REQUEST`, `HOST_BOOKING_FAILED`, `OTHER`                |
| `WITHDRAW`                   | optional | `NO_LONGER_NEEDED`, `ANOTHER_LENDER`, `CHANGED_CIRCUMSTANCES`, `OTHER`                                   |
| (migration only)             |          | `MIGRATED`                                                                                               |

- **D-13 Signature evidence** (AC-11, AC-24, AC-38). `RECORD_SIGNATURE` requires `signedOn` and `documentReference`,
  stored in its history row. `signedOn` may not be later than today (from the `Clock`) or earlier than the date of
  the latest `SEND_CONTRACT` entry, both in the business time zone (D-20; revised on 22 Dec 2026, when both were
  UTC). LP-8 later fills both from the e-signature provider's event.
- **D-14 Roles** (AC-25). Each action declares its role in the transition table, and the history records it as
  `actor_role`. Actions done by hand until LP-8 and LP-19 are Assessor actions; those features record their events
  with the System role. `EXPIRE` is always System: only the expiry job does it. Nothing checks the caller's role until
  LP-4, which also records the user.
- **D-15 Migration** (AC-27). A Flyway `V2` migration adds the `version`, `reinstated_from_id` and `last_changed_at`
  columns (`last_changed_at` set to `created_at` for existing rows), an index on `status` and `last_changed_at` for
  the expiry job, the `loan_status_change` table and the new statuses; maps `APPROVED` to `CREDIT_APPROVED` and
  `REJECTED` to `DECLINED`; and writes one history row per existing application (from none to its status, action
  `MIGRATED`, role System, and reason code `MIGRATED` for the declined ones).
- **D-20 Business time zone** (AC-38, AC-39, AC-28). One setting, `loanportal.time-zone` (default
  `Australia/Sydney`, where the lender works), is the zone of the application's `Clock`. It is bound as a `ZoneId`,
  so a value that isn't a known zone stops the app at startup rather than at the first date it takes (AC-39);
  TC-39.1 confirms that the error names the setting. An instant doesn't depend on a clock's zone, so every
  stored and returned time stays UTC (the mapper returns times in UTC); what changes is each date taken from the
  clock: today, for `signedOn` (D-13), and the date of the latest `SEND_CONTRACT`. The expiry job's cron runs in the
  same zone (D-16). Expiry's 30 days are measured between instants, so they don't change. Nothing else may take
  the time or the zone (TC-38.4), and the JVM's default zone is pinned to UTC, in `main()` and in Surefire's
  `argLine`, so a date taken without the `Clock` is wrong on a developer's machine in Sydney too, not only on a UTC
  server (TC-38.5; added on 22 Dec 2026 at the user's request). Why not UTC: in UTC, a
  signature recorded before 11:00 Sydney time in summer (10:00 in winter) and dated that day is rejected as in the
  future, and a contract sent then is dated the day before (INC-37).

## Security and privacy

- **Who may call it:** anyone, until LP-4 adds authentication, roles and ownership. This is an accepted risk for a
  learning project that isn't deployed: the README already says it isn't for production use. Each action's role is
  recorded so LP-4 can enforce it without changing the workflow. LP-4 answers 404, not 403, for another applicant's
  application, so IDs don't reveal which applications exist. The history (D-18) shows reason text to any caller
  until then; LP-4 decides which roles may read it, and whether an applicant sees their own history without it.
- **Personal data:** `reasonText` is free text and may contain personal information about the applicant. It is
  stored only in the history, never written to the application log, and limited to 500 characters. Reinstating
  copies the applicant's details into a new row and expires the old one. Test data is synthetic only.
- **Input limits and abuse:** `action` and `reasonCode` are enums and every text field is bounded, so every request
  has a small, fixed cost. Reading the history takes only the path `id`, an `int64`; anything else is a 400. Its
  answer grows with the number of status changes (see Non-functional). An action changes at most one row and writes
  one history row; `REINSTATE` adds one row, at most once per application. The list's `status` (D-19) is an enum of
  11 values, so it adds no unbounded input; it only narrows the list, and shows nothing the list without it doesn't
  already show to any caller until LP-4.
- **Logging and audit:** each status change is logged at INFO with the application ID, the action and the statuses,
  without the reason text. The history table is the first part of the audit trail LP-4 completes. Reading the
  history is not logged: it changes nothing, and LP-4 records who read what.
- **Business time zone (D-20):** no change to who may call what. The zone is a setting, not a request value, so no
  caller can choose the date they are checked against; log lines keep their UTC times.

## Data

- New: `loan_status_change`, one row per status change, kept for as long as the application (no deletion; the
  retention period for real loan records would be set with LP-4's audit log). Changed: `loan_application` gets
  `version`, `reinstated_from_id`, `last_changed_at` and the new status values.
- Expired applications are kept, with their personal data, but left out of lists. Deleting or anonymising them after
  a retention period is decided with LP-21 and LP-4.
- Schema changes go through Flyway from now on; Hibernate validates the schema instead of updating it.
- The history endpoint (D-18) only reads `loan_status_change`: no schema change.
- The list filtered by status (D-19) only reads `loan_application`: no schema change.
- The business time zone (D-20): no schema change; stored times stay UTC, and `signedOn` was already a date.

## Non-functional

- **Performance:** an action is one read, one update and one insert in a single transaction; listing the actions
  evaluates each condition once.
- **Consistency:** the status and its history row commit together or not at all; concurrent actions are resolved by
  optimistic locking (D-5).
- **Observability:** the INFO log line per status change (see Security and privacy).
- **Availability:** no change; no external system is involved yet. If the expiry job misses a day, the next run
  expires everything that is due, so nothing is lost but a day's delay.
- **Expiry job:** one indexed query a day, then one short transaction per expiring application.
- **History (D-18):** one primary-key read and one read on the index `(loan_application_id, id)`. The history isn't
  paged: the full path (W-1) has 7 rows, and only `PUT_ON_HOLD` and `RELEASE_HOLD` can repeat, each a deliberate
  assessor action. Page it when LP-8 and LP-19's automatic events can make histories long.
- **The list filtered by status (D-19):** the same query as the list without a status, on `status`, which D-15's
  index on `(status, last_changed_at)` can serve for one status (whether PostgreSQL uses it is the planner's choice,
  not checked here); it returns no more rows than the list without a status. Neither list is paged; paging both is
  left to when the number of applications needs it, with LP-29's "changed since" pages.
- **The business time zone (D-20):** no cost; the zone rules come with the JDK, so a change to Australia's daylight
  saving reaches the app with a JDK update.
