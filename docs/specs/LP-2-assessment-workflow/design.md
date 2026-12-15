# LP-2 Assessment workflow: design

Each design item names the acceptance criteria it serves. Status: see [acceptance-criteria.md](acceptance-criteria.md).

## Context and fit

The workflow belongs to the `loan` feature package of the core application, the modular monolith described in
[docs/architecture.md](../../architecture.md) ([ADR 0001](../../adr/0001-modular-monolith.md)). The new endpoints are
defined in `api.yml` first ([ADR 0002](../../adr/0002-contract-first-api.md)), and the history is stored in
PostgreSQL ([ADR 0003](../../adr/0003-postgresql.md)) through Flyway migrations, added on Day 4 before this feature.
`architecture.md` gets a state diagram of the statuses and actions. Later features plug into this workflow rather
than changing it: conditions (LP-23, LP-20, LP-6, LP-4), role and ownership checks (LP-4), and events that replace
the manual actions (LP-8, LP-19). No new service or external system is needed.

## Workflow

- **D-1 One transition table** (AC-5 to AC-18, AC-20, AC-22). A `LoanWorkflow` class in `loan.service` holds the
  table in acceptance-criteria.md: for each action, the statuses it may start from, the status it leads to, its role,
  and its reason and evidence rules. Performing an action, listing the available actions and rejecting a disallowed
  action all read this one table, so the rules live in one place. A final status appears in no action's "from" list,
  except Withdrawn for `COPY`, which doesn't change it.
- **D-2 Statuses** (AC-1, AC-27). `LoanStatus` gains `DRAFT`, `IN_ASSESSMENT`, `CREDIT_APPROVED`, `CONTRACT_SENT`,
  `CONTRACT_SIGNED`, `ON_HOLD`, `SETTLED`, `DECLINED` and `WITHDRAWN`, keeps `SUBMITTED`, and loses `APPROVED` and
  `REJECTED`. Both enums change, the entity's and the one generated from `api.yml`, mapped by name as today.
- **D-3 Create and change** (AC-1 to AC-4). Creating saves a `DRAFT` and records its first history entry (from none,
  action `CREATE`, role Applicant). Changing is allowed only for a `DRAFT`, using the existing
  `LoanApplicationNotEditableException` (409). The field rules in `api.yml` don't change. Every field of an
  application is required today, so a Draft is always complete and `SUBMIT` has no extra check; a field added later
  that may be empty in a Draft but is needed to submit becomes a condition of `SUBMIT` (D-6).
- **D-4 Repeats** (AC-19). An action is a repeat when the application's latest history entry was made by the same
  action; a repeat returns 200 with the application unchanged and writes no history. `COPY` is a repeat when the
  application already has a copy, and returns that copy. Repeats are checked before the transition table, so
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
- **D-8 Copy** (AC-17, AC-19). `COPY` creates a new application with the original's details, status `DRAFT`, and
  `copied_from_id` pointing at the original; its first history entry has action `COPY`. The original gets no history
  entry, because its status doesn't change. The answer is 201 with the new application and its `Location`; a repeat
  answers 200 with the existing copy. Conditions start afresh on the copy: nothing is carried over but the details.

## API

- **D-9 Operations** (AC-5 to AC-26).

| Method and path                           | Body                                                                                                                                                                                   | Answers                                                          |
|-------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------|
| `POST /api/loanApplications/{id}/actions` | `{"action": "DECLINE", "reasonCode": "AFFORDABILITY", "reasonText": "..."}`, or for a signature `{"action": "RECORD_SIGNATURE", "signedOn": "2026-12-15", "documentReference": "..."}` | 200 `LoanApplicationResponse`; 201 for a new copy; 400; 404; 409 |
| `GET /api/loanApplications/{id}/actions`  | none                                                                                                                                                                                   | 200 list of `ActionOption`; 404                                  |

  `ActionOption` is `{"action", "role", "available", "reasonCodes": [...], "reasonRequired", "conditions": [{"name",
  "met", "reason"}]}`. `action`, `reasonCode` and `role` are enums in `api.yml`; `reasonText` has `maxLength: 500`,
  `documentReference` `minLength: 1` and `maxLength: 100`, and `signedOn` is a date, so the generated annotations
  reject unknown values and long text (AC-23, AC-24). The rules that depend on the action (which fields it accepts or
  requires, the codes it accepts, text for `OTHER`, the signing date against the contract's sending date) are checked
  in `LoanWorkflow` and answered as 400 naming the field. `LoanApplicationResponse` gains `copiedFromId`.
- **D-10 Errors** (AC-3, AC-8, AC-18, AC-21, AC-23, AC-24, AC-26). New business rule exceptions in `loan.exception`,
  each extending `ErrorResponseException`: `ActionNotAllowedException` (409, names the action, the current status and
  the available actions), `ConditionsNotMetException` (409, names each unmet condition and why) and
  `InvalidActionInputException` (400, names the field and the rule). The existing
  `LoanApplicationNotFoundException` gives the 404.

## Reasons, evidence and history

- **D-11 History** (AC-25). A `loan_status_change` table: `id`, `loan_application_id`, `from_status` (empty for
  `CREATE` and `COPY`), `to_status`, `action`, `actor_role`, `reason_code`, `reason_text`, `signed_on`,
  `document_reference`, `changed_at`. One row per status change, written in the same transaction as the change, never
  updated or deleted. Time comes from the injected `Clock`.
- **D-12 Reason codes** (AC-9, AC-12, AC-13, AC-16, AC-23, AC-27). `OTHER` always needs text; text is optional for
  the other codes.

| Action                       | Reason   | Codes                                                                                                    |
|------------------------------|----------|----------------------------------------------------------------------------------------------------------|
| `DECLINE`                    | required | `CREDIT_HISTORY`, `AFFORDABILITY`, `SECURITY_VALUE`, `LENDING_POLICY`, `INCOMPLETE_INFORMATION`, `OTHER` |
| `RECORD_CONTRACT_NOT_SIGNED` | required | `BORROWER_DECLINED`, `CONTRACT_EXPIRED`, `OTHER`                                                         |
| `PUT_ON_HOLD`                | required | `FRAUD_REVIEW`, `AWAITING_DOCUMENTS`, `APPLICANT_REQUEST`, `HOST_BOOKING_FAILED`, `OTHER`                |
| `WITHDRAW`                   | optional | `NO_LONGER_NEEDED`, `ANOTHER_LENDER`, `CHANGED_CIRCUMSTANCES`, `OTHER`                                   |
| (migration only)             |          | `MIGRATED`                                                                                               |

- **D-13 Signature evidence** (AC-11, AC-24). `RECORD_SIGNATURE` requires `signedOn` and `documentReference`, stored
  in its history row. `signedOn` may not be later than today (from the `Clock`) or earlier than the date of the
  latest `SEND_CONTRACT` entry. LP-8 later fills both from the e-signature provider's event.
- **D-14 Roles** (AC-25). Each action declares its role in the transition table, and the history records it as
  `actor_role`. Actions done by hand until LP-8 and LP-19 are Assessor actions; those features record their events
  with the System role. Nothing checks the caller's role until LP-4, which also records the user.
- **D-15 Migration** (AC-27). A Flyway `V2` migration adds the `version` and `copied_from_id` columns, the
  `loan_status_change` table and the new statuses; maps `APPROVED` to `CREDIT_APPROVED` and `REJECTED` to `DECLINED`;
  and writes one history row per existing application (from none to its status, action `MIGRATED`, role System, and
  reason code `MIGRATED` for the declined ones).

## Security and privacy

- **Who may call it:** anyone, until LP-4 adds authentication, roles and ownership. This is an accepted risk for a
  learning project that isn't deployed: the README already says it isn't for production use. Each action's role is
  recorded so LP-4 can enforce it without changing the workflow. LP-4 answers 404, not 403, for another applicant's
  application, so IDs don't reveal which applications exist.
- **Personal data:** `reasonText` is free text and may contain personal information about the applicant. It is
  stored only in the history, never written to the application log, and limited to 500 characters. A copy duplicates
  the applicant's details into a new row. Test data is synthetic only.
- **Input limits and abuse:** `action` and `reasonCode` are enums and every text field is bounded, so every request
  has a small, fixed cost. An action changes at most one row and writes one history row; `COPY` adds one row, at
  most once per application.
- **Logging and audit:** each status change is logged at INFO with the application ID, the action and the statuses,
  without the reason text. The history table is the first part of the audit trail LP-4 completes.

## Data

- New: `loan_status_change`, one row per status change, kept for as long as the application (no deletion; the
  retention period for real loan records would be set with LP-4's audit log). Changed: `loan_application` gets
  `version`, `copied_from_id` and the new status values.
- Schema changes go through Flyway from now on; Hibernate validates the schema instead of updating it.

## Non-functional

- **Performance:** an action is one read, one update and one insert in a single transaction; listing the actions
  evaluates each condition once.
- **Consistency:** the status and its history row commit together or not at all; concurrent actions are resolved by
  optimistic locking (D-5).
- **Observability:** the INFO log line per status change (see Security and privacy).
- **Availability:** no change; no external system is involved yet.
