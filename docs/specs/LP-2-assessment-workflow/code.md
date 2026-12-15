# LP-2 Assessment workflow: code

Status: see [acceptance-criteria.md](acceptance-criteria.md).

## Tasks

Each small enough for one agent session, started with this spec and the task. Tests come before code.

- [x] 0. Flyway first (Day 4 plan): `V1` creates today's schema, and Hibernate switches to `validate`.
- [ ] 1. State machine: the statuses in both enums (D-2), `LoanWorkflow` with the transition table, repeats, holds,
  reason and evidence rules (D-1, D-4, D-7, D-12, D-13), and `ActionCondition` (D-6). Unit tests TC-5.1 to TC-20.1
  and TC-22.1 to TC-24.4 at service level, and properties P-1 to P-6 with jqwik (its first use in the project).
- [ ] 2. Persistence and history: `V2` migration (D-15), `version` and `copied_from_id` columns (D-5, D-8),
  `loan_status_change` entity and repository (D-11); create as Draft and change only a Draft (D-3); `COPY` (D-8).
  Repository tests TC-21.1, TC-25.1 and TC-27.1.
- [ ] 3. API: the two operations and schemas in `api.yml` (D-9), the controller, the exceptions (D-10). Web tests
  TC-1.1 to TC-4.1, TC-17.1, TC-18.1, TC-23.1 to TC-24.4 and TC-26.1.
- [ ] 4. Documents: README API table, the Postman loan-applications collection (statuses and an "Actions" folder
  following W-1 to W-7), `architecture.md` with a state diagram, `CHANGELOG.md`, and the proposed `AGENTS.md` change
  (new applications start as Draft; only Drafts can be changed; actions go through `LoanWorkflow`).

## Implementation notes

- The `AGENTS.md` Architecture section says new applications are `SUBMITTED` and only `SUBMITTED` ones can be
  updated. That stops being true with task 2: propose the change for approval, don't make it silently.
- Task 0 changed the plan: the repository test no longer keeps its own schema setting. It runs the Flyway migrations
  and Hibernate validates against them, so it also checks that each migration matches the entities on PostgreSQL.
