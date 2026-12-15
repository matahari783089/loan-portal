# 0005 The loan workflow as one transition table

**Status:** Accepted, 15 Dec 2026, with the LP-2 design. Numbered 0005 because 0004 is reserved for the Day 13
messaging decision, which ADR 0001 already names.

## Context

LP-2 gives every loan application a status and named actions that move it: eleven statuses, thirteen actions, holds
that return to the status before them, reinstating, expiry by a daily job, and conditions that other features add
(credit check LP-23, affordability LP-20, valuation LP-6, manager approval LP-4). The same rules must answer three
questions consistently: may this action run now, where does it lead, and which actions can a user see. Later features
replace manual actions with events (LP-8, LP-19) and enforce roles (LP-4) without rewriting the workflow.

The spec already states the rules as a table ("Actions" in the LP-2 acceptance criteria), and agents write most of
the code, so the code should be checkable against that table line by line.

## Options considered

1. **One transition table in plain Java:** a `LoanWorkflow` holding, per action, the statuses it may start from, where
   it leads, its role and its reason rules. A pure `decide()` reads the table and returns a decision; the service
   stores the change and its history. Conditions are separate beans.
2. **The GoF State pattern:** a class per status (`DraftState`, `SubmittedState`, …), each with a method per action it
   allows. Behaviour per status sits together, but the rules spread over eleven classes; "which actions are
   available?" means asking every class, and rules that apply to many statuses (withdraw, hold) repeat.
3. **Spring Statemachine:** states, events, guards and actions declared in the framework, with nested and history
   states built in. A heavy dependency for eleven statuses; the machine's state has to be kept in step with the
   database row; and its GitHub README says the project is no longer actively maintained (checked 15 Dec 2026).
4. **Event sourcing:** the history is the source of truth and the status is replayed from it. It would make the audit
   trail and "the status before the hold" natural, but brings projections, rebuilds and event versioning that this
   project doesn't need. It can be combined with any of the above, later, if the audit needs grow.

## Decision

Option 1. The workflow is one transition table in `LoanWorkflow` (LP-2 D-1), with these patterns:

- **Functional core, imperative shell:** `decide()` and `options()` only decide, from a `WorkflowState` snapshot; the
  service owns the transaction, the update and the history row.
- **Specification, through dependency injection:** each condition is an `ActionCondition` bean, so a feature adds one
  without changing the workflow. `REINSTATE`'s "submitted before it was withdrawn" is the one built-in condition,
  because it reads the history rather than the application.
- **Command object:** an `ActionRequest` carries the action with its reason or evidence, checked as one unit.
- **Idempotent receiver:** repeating the action that made the latest change answers 200 and changes nothing.
- **Optimistic concurrency:** a `@Version` column; of two actions at once, one wins and the other gets 409.
- **Append-only audit log:** `loan_status_change` rows are never updated or deleted. It sits beside the status; it
  isn't the source of it.
- **History state:** `RELEASE_HOLD` returns to the status recorded when the hold started.
- **Internal actions:** an action marked internal (`EXPIRE`) is decided by the same table but never listed or accepted
  from users; LP-8 and LP-19 events can use the same flag.

## Consequences

- The rules are in one place and match the spec's table, so a reviewer, or an agent, can check one against the
  other.
- Because `decide()` is pure, a test can walk every reachable state and try every action in milliseconds; LP-2's
  properties P-1 to P-6 do that, with no property-testing library (INC-27).
- The table is our own design and has to be learned; behaviour beyond "from, to, role, reason, conditions", such as
  creating the reinstated Draft, lives in the service.
- Adding a status or action means editing the table and both `LoanStatus` enums; the table checks at startup that
  every action has a rule.
- If statuses ever need nesting or parallel regions, revisit options 3 and 4 in a new ADR.

## Caveats

Added 15 Dec 2026 (CHG-16):

- **The state diagram is kept by hand.** `architecture.md` draws the statuses and actions, but nothing generates it
  from `LoanWorkflow`'s table, so a change to the table can leave the picture wrong (INC-28 was a spec with no
  diagram at all). Update both in the same change; a test that checks the diagram against the table would catch it.
- **Two status enums must stay in step.** The entity's `LoanStatus` and the one generated from `api.yml` are mapped by
  name. For a constant added only to the entity, MapStruct raises an error by default unless a `@ValueMapping` covers
  it ([MapStruct 1.6.3 reference](https://mapstruct.org/documentation/stable/reference/html/), "Mapping enum to enum
  types"; `EXPIRE` has one in `LoanApplicationMapper`). One added only to `api.yml` goes unnoticed, because nothing
  maps API statuses to the entity.
- **State is worked out from the whole history.** Each action reads every history row of its application
  (`LoanApplicationService.state()`), so the cost grows with the history. If histories grow long, store what the
  workflow needs on the application instead.
