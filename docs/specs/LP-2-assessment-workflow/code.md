# LP-2 Assessment workflow: code

Status: see [acceptance-criteria.md](acceptance-criteria.md).

## Tasks

Each small enough for one agent session, started with this spec and the task. Tests come before code.

- [x] 0. Flyway first (Day 4 plan): `V1` creates today's schema, and Hibernate switches to `validate`.
- [x] 1. State machine: the statuses in both enums (D-2), `LoanWorkflow` with the transition table, repeats, holds,
  reason and evidence rules (D-1, D-4, D-7, D-12, D-13), `REINSTATE`'s built-in condition (D-8) and `ActionCondition`
  (D-6). Unit tests TC-5.1 to TC-20.1, TC-22.1 to TC-24.4, TC-28.4, TC-28.7, TC-30.1 and TC-30.2 at service level
  (TC-23.6, an unknown action, is a web test in task 3), and properties P-1 to P-6 by walking every reachable state
  (no jqwik: see INC-27).
- [x] 2. Contract, persistence and history. First the two operations and schemas in `api.yml` (D-9), regenerated, so
  the service returns the generated models (INC-31); the actions get their own tag, so their interface
  (`LoanApplicationActionsApi`) waits for task 3's controller. Then the `V2` migration (D-15), `version` and
  `reinstated_from_id` columns (D-5, D-8), `loan_status_change` entity and repository (D-11); create as Draft and
  change only a Draft (D-3); `REINSTATE` (D-8); Expired left out of the list (D-17); `last_changed_at` kept up to
  date (D-16). Repository tests TC-21.1, TC-25.1 and TC-27.1.
- [x] 2b. Expiry (D-16): the repository query for Drafts and Withdrawn, `ApplicationExpiryJob`
  with its two settings, and `@EnableScheduling`. Tests TC-28.1 to TC-28.3, TC-28.5 and TC-28.6, with a fixed
  `Clock`.
- [x] 3. API: the controller implements `LoanApplicationActionsApi`; the exceptions and the 409 for a concurrent
  change (D-5, D-10). Web tests TC-1.1 to TC-4.1, TC-5.1, TC-17.1, TC-18.1, TC-21.1, TC-22.1, TC-23.1, TC-23.4,
  TC-23.6, TC-26.1, TC-29.1 and TC-31.2; the rest of TC-23 and TC-24 and TC-31.1 are tested in the workflow, service
  and repository tests (see the notes).
- [x] 4. Documents: README API table, the Postman loan-applications collection (statuses and an "Actions" folder
  following W-1 to W-7), the expiry settings in the README, `architecture.md` (its state diagram is already there),
  `CHANGELOG.md`, and the proposed `AGENTS.md` change (new applications start as Draft; only Drafts can be changed;
  actions go through `LoanWorkflow`).

## Implementation notes

- Task 2: the history's `action` is `StatusChangeAction`, every `LoanAction` plus `CREATE` and `MIGRATED`, which
  aren't workflow actions; a test keeps the two enums in step. An entry from no status (`CREATE`, `MIGRATED`, a
  reinstated Draft's `REINSTATE`) made the application, so it doesn't count as the latest change for repeats.
- Task 2 sets `last_changed_at`, because V2 makes it NOT NULL; task 2b only reads it.
- Task 3's web tests check what only HTTP shows: status codes, `Location`, problem details, and the 400s raised
  before the service (bean validation for TC-4.1 and TC-23.4; an action `api.yml` doesn't list for TC-23.6 and
  TC-29.1). The rules behind TC-17.1, TC-18.1, TC-23.1 to TC-24.4, TC-26.1 and TC-31.1 are tested where they live,
  in `LoanWorkflowTest`, `LoanApplicationServiceTest` and the repository test; the web tests take one case of each
  kind of answer. Spring's own 400 details don't name the field, so `ApiExceptionHandler` now does, for request
  bodies as it already did for parameters.

- The `AGENTS.md` Architecture section says new applications are `SUBMITTED` and only `SUBMITTED` ones can be
  updated. That stops being true with task 2: propose the change for approval, don't make it silently.
- Task 0 changed the plan: the repository test no longer keeps its own schema setting. It runs the Flyway migrations
  and Hibernate validates against them, so it also checks that each migration matches the entities on PostgreSQL.
