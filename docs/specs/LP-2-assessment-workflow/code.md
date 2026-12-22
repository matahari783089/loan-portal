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
- [x] 5. Status history through the API (D-18), Day 5, with `/new-endpoint`. First `GET
  /api/loanApplications/{id}/history`, `StatusChange` and the `StatusChangeAction` enum in `api.yml`, regenerated
  (INC-31). Then the tests, failing first: TC-32.1 to TC-32.3 and TC-33.1 as web tests on
  `LoanApplicationActionsController`; TC-33.1 in `LoanApplicationServiceTest`; the `LoanStatusChange` to
  `StatusChange` mapping in `LoanApplicationMapperTest`; TC-32.4 in the repository test; and a test that keeps the
  entity's and the generated `StatusChangeAction` in step. Then the code: the repository query, newest first by `id`,
  as a derived Spring Data method (`findByLoanApplicationIdOrderByIdDesc`, the query reviewed on Day 5); the service
  method; the mapper method; and the controller method. Then the README API table, a "History" request with tests in
  the Postman "Actions" folder, the audit line in `architecture.md` ("Logging, audit and time": the history can be
  read through the API), and `CHANGELOG.md`.
- [x] 6. The list filtered by status (D-19), Day 6, with `/new-endpoint`. First the optional `status` query
  parameter on `listLoanApplications` in `api.yml`, of the existing `LoanStatus` schema, and its summary saying
  "newest first (LP-2 AC-37)", as the history's does, regenerated (INC-31). Then
  the tests, failing first: TC-34.4, TC-35.1 and TC-35.2 as web tests on `LoanApplicationController` (what only HTTP
  shows: the value reaching the service, the 200 and the 400s); TC-34.3 and TC-36.1 in
  `LoanApplicationServiceTest` (no query for Expired); TC-34.1, TC-34.2 and P-7 for the 10 statuses other than Expired
  (one application or more in every status, checked for each) in the repository test, where the filtering happens;
  Expired's part of P-7 is TC-36.1 in the service test, where its rule lives; TC-37.1, newest first, in the repository
  test too. TC-31.1's tests move to the new query with the same expected results. Then the code: the query
  `findInStatuses`, newest first, replacing `findByStatusNotOrderByIdAsc`,
  the service method with its choice of statuses and the Expired rule, the API-to-entity `LoanStatus` mapping
  in the mapper, the controller method, and `ApiExceptionHandler` only if TC-35.1 shows Spring's detail doesn't name
  `status`. Then the README API table (the list's row says newest first and the `status` parameter), a "List by
  status" request with tests in the Postman loan-applications collection, and `CHANGELOG.md`, which says the list's
  order changed for existing callers.

## Implementation notes

- Task 6: the regenerated interface changed an existing method, so the tests needed a skeleton to compile against:
  the controller passing `status` on, the service ignoring it, and the query. Against it, exactly TC-34.3 and TC-36.1
  failed (2 of 278), for the expected reasons. TC-35.1 and TC-35.2 passed at once: Spring's own 400 detail for a
  value the enum can't convert names `status`, so `ApiExceptionHandler` is unchanged. TC-34.4 and the repository
  tests also passed before the code: the controller only passes the value on, and a query is its own implementation.
  `findIdsDueToExpire` is newest first too, for consistency; the job's result doesn't depend on its order.

- Task 5: the generated `com.example.loanportal.api.model.StatusChangeAction` has the same simple name as the
  entity's enum, as the two `LoanStatus` enums do; the mapper maps them by constant name. The new derived query
  `findByLoanApplicationIdOrderByIdDesc` sits beside the existing `findByLoanApplicationIdOrderByIdAsc`, which the
  workflow keeps using to find the latest change; TC-32.4 runs against the new one.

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
