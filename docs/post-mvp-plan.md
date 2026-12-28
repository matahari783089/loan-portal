# Post-MVP plan

The day-by-day steps for the features in the backlog's [Post-MVP section](backlog.md#post-mvp). They were cut from the
[learning plan](learning-plan.md) on 17 and 18 Dec 2026 and restored here from git history (the version before
`17e5861`) on 28 Dec 2026, so that the work isn't lost.

**Before using any of it:**
- The text is as it was planned in mid-December, and nothing in it has been checked again. Check each tool at its source
  first, and fit the steps to the application as it is by then.
- "Day n" in the text means a day of that old plan, unless it says "learning plan". "Day 13", which several steps build on, is the decision on messaging
  (ADR 0004), now Day 11 of the learning plan.
- Each feature starts with its spec, as `AGENTS.md` says.

| Feature                                                      | Old days             | Builds on                                                              |
|--------------------------------------------------------------|----------------------|------------------------------------------------------------------------|
| ABN Lookup MCP server                                        | 11                   | Nothing                                                                |
| LP-5 Business borrower verification                          | 12                   | The ABN Lookup MCP server                                              |
| LP-7 Title search                                            | 14                   | LP-6                                                                   |
| LP-8 Contract e-signature                                    | 15                   | LP-2, ADR 0004                                                         |
| LP-9 AI pre-assessment summary                               | 19                   | LP-6; LP-5 and LP-7 for flags                                          |
| LP-10 Applicant screens and more assessor panels             | 20, 21               | The Applicant role; LP-8 to sign; LP-5, LP-7 and LP-9 for their panels |
| LP-19 Core banking (host) integration                        | 22, 23               | LP-2, ADR 0004                                                         |
| Conversion to Gradle                                         | 24                   | Nothing                                                                |
| LP-24 Multi-lender platform                                  | 25, 26               | LP-4                                                                   |
| LP-25 Consumers of the event stream                          | 27, 28               | LP-25's stream                                                         |
| LP-27 Public partner API                                     | 29, 30               | LP-24, LP-16                                                           |
| LP-13 Credit policy assistant                                | Level 4              | Nothing                                                                |
| LP-26 Usage metering and billing ledger                      | Level 4              | LP-24, LP-15                                                           |
| LP-4 Applicants sign in                                      | No steps planned yet | LP-4                                                                   |
| LP-20 Expenses from statements; publishing without a release | Level 4              | LP-20, LP-12                                                           |

## Business checks

### Building an MCP server (ABN Lookup)
*Old Day 11.*

**Skills:** writing an MCP server
*Before today:* register for an ABN Lookup GUID (free; arrives by email).

**Where to work:** IntelliJ to write and debug the MCP server (breakpoints in `lookup_abn` are worth it). Desktop app to connect it and ask the ABN questions.

- [ ] **10 min**: Plan
- [ ] **90 min**: Build a small MCP server (Java MCP SDK or TypeScript) with `lookup_abn` and `search_business_name`.
- [ ] **30 min**: Connect it to Claude Code and test with real ABNs.
- [ ] **40 min**: Error handling: unknown ABN, cancelled ABN, timeouts. Commit.
- [ ] **10 min**: Log

**Done when:** Claude Code answers "is ABN … active and GST-registered?" through your server.

### LP-5 business borrower verification
*Old Day 12.*

**Skills:** integration design, resilience, contract tests

**Where to work:** IntelliJ: the ABN client, timeouts, retries and the WireMock tests are close-up Java work. Desktop app only for `/spec`.

- [ ] **10 min**: Plan
- [ ] **20 min**: Spec LP-5 with `/spec`.
- [ ] **70 min**: ABN client inside loan-portal with timeouts, retries and a clear failure mode when the register is down. Use your MCP server to explore real responses.
- [ ] **50 min**: WireMock tests (no real calls in CI): name mismatch, cancelled ABN, service down.
- [ ] **20 min**: Review, build, merge.
- [ ] **10 min**: Log

**Done when:** business applications show ABN status, and the flags are tested.

### LP-7 title search
*Part of old Day 14, which ran it in parallel with LP-6.*

- [ ] In loan-portal: `title-api.yml` and WireMock stubs (clear title, mortgage, caveat, owner mismatch).

## Contract and AI summary

### LP-8 contract e-signature (DocuSign)
*Old Day 15.*

**Skills:** real third-party integration, reliable webhooks, idempotency, secrets handling
*Before today:* create the free DocuSign developer account.

**Where to work:** IntelliJ: the JWT-grant set-up, the provider interface and the callback tests are debugging-heavy. Check the envelope in your own browser; keep the DocuSign keys in `.env` whichever tool you use. Real status callbacks need a public HTTPS address, so use a tunnel (e.g. ngrok or Cloudflare Tunnel) to see one arrive; the tests never depend on it.

- [ ] **10 min**: Plan
- [ ] First, from old Day 13, so extra time: create the `esign-service` module with its own `api.yml`. One test sends a
  command and receives the reply event over a real Artemis (Testcontainers), as `valuation-service` does on Day 11 of
  the learning plan.
- [ ] **25 min**: DocuSign JWT-grant set-up; keys only in `.env`.
- [ ] **50 min**: In `esign-service`: a `SendContract` command sends the contract from the demo environment, provider behind an interface; status changes go back to loan-portal as events over Artemis.
- [ ] **50 min**: Status callbacks: verify DocuSign's HMAC signature; acknowledge only after processing succeeds, so DocuSign retries otherwise; an envelope is complete only when every document is signed; a callback for an envelope already processed is ignored. Tests replay recorded callbacks: duplicate, partly signed, forged signature, loan-portal down.
- [ ] **25 min**: Reconciliation job: ask DocuSign for the status of envelopes still pending here, and alert on any difference. gitleaks check before commit.
- [ ] **10 min**: Review, build, merge.
- [ ] **10 min**: Log

*If time allows:* Dropbox Sign in test mode as a second provider.

**Done when:** a credit approved application sends a real (non-binding) envelope, its status updates from a callback, and the duplicate, partly signed, forged and loan-portal-down callbacks each have a passing test.

### LP-9 AI pre-assessment summary (Claude API)
*Old Day 19.*

**Skills:** LLMs in production: structured output, tool use, privacy, evaluation

**Where to work:** IntelliJ: the Anthropic Java SDK code, debugging real calls, and running the evaluation set as tests.

- [ ] **10 min**: Plan
- [ ] **80 min**: Anthropic Java SDK: structured output (JSON schema for the summary), and a tool to fetch application facts instead of pasting everything in.
- [ ] **30 min**: Minimise personal data sent, label output as AI-generated, audit-log each call.
- [ ] **50 min**: Evaluation set: 5 sample applications with expected flags; run it and fix the prompt until it passes.
- [ ] **10 min**: Log

**Done when:** the summary endpoint works and the evaluation set passes.

## Screens

### LP-10 applicant screens and more assessor panels
*Parts of old Days 20 and 21. The rest is in the learning plan, Days 15 and 16, except the
assessor's work queue, which stays in the backlog's LP-10 but has no day yet.*

- [ ] **90 min**: Applicant flow: submit an application, repayment calculator, track status.
- [ ] Assessor screens: valuation, title, ABN and AI-summary panels on the application detail.

**Done when:** an applicant can submit and track an application in the browser.

## Core banking

Lending platforms sit next to the bank's core banking system (the host), which holds the customer and the loan
account. You don't control it, so the interesting part is the integration, not the host. Build a thin simulated host
with fault switches.

### LP-19 part 1: the simulated host and customer lookup
*Old Day 22.*

**Skills:** anti-corruption layer, idempotency keys, testing against unreliable systems

**Where to work:** Desktop app for the spec and for scaffolding the stub module. IntelliJ for the anti-corruption layer and the fault tests.

- [ ] **10 min**: Plan
- [ ] **20 min**: Spec LP-19 with `/spec`; split it into today (host stub, customer) and tomorrow (booking, settlement, updates, reconciliation).
- [ ] **70 min**: `core-banking-stub` module with its own `host-api.yml` and an in-memory store: find or create a customer by customer number, and book a loan account with an idempotency key. Fault switches: time out, fail, answer twice, and fail *after* doing the work.
- [ ] **60 min**: In loan-portal, a host client behind an interface that translates the host's customer model into loan-portal's own (the anti-corruption layer); customer lookup or creation before submission. Tests for each fault switch.
- [ ] **10 min**: Log

**Done when:** booking the same loan twice with the same idempotency key creates one account, including when the first call timed out after the host did the work.

### LP-19 part 2: settlement, host updates and reconciliation
*Old Day 23.*

**Skills:** sagas and compensation, idempotent consumers, reconciliation

**Where to work:** IntelliJ for the settlement flow and consumers. Desktop app's Terminal pane to watch Artemis queues while you trigger faults.

- [ ] **10 min**: Plan
- [ ] **60 min**: Settlement as a saga: contract signed → book the loan account (idempotency key from the application) → mark settled. If booking fails, put the application on hold with a reason and raise an alert. Outgoing messages go through the outbox.
- [ ] **40 min**: Host updates over Artemis (account number assigned, arrears status): idempotent consumer, redelivery limit, dead-letter queue. Test a duplicate and a poison message.
- [ ] **40 min**: End-of-day reconciliation: compare loans booked in the host with loans settled in loan-portal; alert on any difference. Test it by telling the stub to "lose" a booking.
- [ ] **20 min**: Review, build, merge. Add a short section on the host integration to `docs/how-i-build-with-agents.md`.
- [ ] **10 min**: Log

**Done when:** every fault switch has a test, no fault books a loan twice or leaves an application half settled, and reconciliation reports the planted difference.

## Build

### Convert the build to Gradle
*Old Day 24.*

**Skills:** Gradle with the Kotlin DSL, version catalogs, convention plugins, proving a migration changed nothing

**Where to work:** IntelliJ for the build scripts and to run both builds. Desktop app's Changes pane to review the
conversion module by module.

Added on Day 4: the project uses Maven until the end, then converts to Gradle, so you have done the same build both
ways. By now it is a multi-module build (Day 13), so this takes the whole day.

- [ ] **10 min**: Plan
- [ ] **20 min**: Record the decision in an ADR, with what Maven and Gradle each do better in this project.
- [ ] **90 min**: Convert module by module, with the Gradle wrapper, `settings.gradle.kts`, a version catalog
  (`gradle/libs.versions.toml`) and a convention plugin for the shared Java 25 and test setup. The hard parts: the
  OpenAPI generator with the `@MultipleOf` template override, MapStruct's annotation processor, the Mockito agent
  for tests, and repositories limited to Maven Central (`repositoriesMode` set to fail on project repositories).
- [ ] **30 min**: Prove nothing changed: the same tests pass in both builds, and the jars hold the same classes,
  migrations and resources. Then remove the Maven files.
- [ ] **20 min**: CI, `deploy-local.ps1`, the Dockerfile, and the commands in `AGENTS.md` and the README. Review,
  build, merge.
- [ ] **10 min**: Log, with a short Maven against Gradle comparison for interviews.

**Done when:** CI is green on Gradle, every test that passed on Maven passes, the local deployment works, and no
Maven file is left.

## Platform: many lenders, consumers, partner API

### LP-24 part 1: keeping lenders apart
*Old Day 25.*

**Skills:** multi-tenancy, database-enforced isolation, testing that isolation holds

**Where to work:** Desktop app for the spec and the ADR. IntelliJ for the migration and the tests.

- [ ] **10 min**: Plan
- [ ] **30 min**: Write the LP-24 spec and stop for approval.
- [ ] **20 min**: An ADR on how lenders are kept apart: a lender column checked on every query, PostgreSQL row-level
  security, or a schema per lender. Weigh the `AGENTS.md` rule that migrations run on H2 and PostgreSQL: row-level
  security or schemas would mean changing it (a CHG). Check each option at its source first (CHG-14), and end with
  cited caveats (CHG-16).
- [ ] **70 min**: A Flyway migration that gives every table its lender; the lender comes from the signed-in user (LP-4),
  and every query is limited to it.
- [ ] **40 min**: Cross-lender tests on every endpoint (by ID, in a list, in a search): the build fails if one succeeds.
- [ ] **10 min**: Log

**Done when:** a user of one lender gets a 404 for every other lender's application, and the tests cover every endpoint.

### LP-24 part 2: lender settings and limits
*Old Day 26.*

**Skills:** per-tenant configuration at runtime, rate limiting, noisy neighbours

**Where to work:** IntelliJ for the code and tests. Desktop app's Terminal pane to run two lenders' traffic at once.

- [ ] **10 min**: Plan
- [ ] **50 min**: Each lender's settings, versioned and published at runtime without a release; each application records
  the version it used. Per-lender credit rules and benchmarks follow when LP-23 and LP-20 are built.
- [ ] **50 min**: Per-lender request limits: a lender over its limit gets a 429 that says when to try again, and a test
  shows one busy lender doesn't slow another.
- [ ] **40 min**: Add a lender without a release, from a standard set of settings. Update `architecture.md`, and propose
  the `AGENTS.md` change (a CHG).
- [ ] **20 min**: Review, build, merge.
- [ ] **10 min**: Log

**Done when:** a new lender is added and used without a release, and a lender over its limit doesn't slow the others.

### LP-25 part 1: the application event stream
*Old Day 27. Publishing the events stays in the learning plan (Day 19); the consumer is what was cut.*

**Skills:** event streams, order per key, consumers that stay correct with bad data

**Where to work:** IntelliJ for the publisher, the consumer and the tests. Desktop app's Terminal pane to watch events
arrive.

- [ ] **10 min**: Plan
- [ ] **30 min**: Write the LP-25 spec and stop for approval.
- [ ] **60 min**: Publish every change from the outbox (Day 13) to the messaging ADR 0004 chose, keyed by application so
  events keep their order per application. An event is published if and only if its change was saved.
- [ ] **70 min**: A consumer, such as a report of applications by status, that uses each event's application version to
  stay correct; tests send it a duplicate, a late and an out-of-order event.
- [ ] **10 min**: Log

**Done when:** the consumer ends in the right state after a duplicate, a late and an out-of-order event.

### LP-25 part 2: replay, bad events and observability
*Old Day 28. The event schema stays in the learning plan (Day 19).*

**Skills:** rebuilding state by replay, dead letters, schema evolution, metrics and tracing

**Where to work:** IntelliJ for the code. Desktop app's browser for the traces and metrics.

- [ ] **10 min**: Plan
- [ ] **40 min**: Rebuild the consumer from scratch by replaying the stream; it ends in the same state.
- [ ] **40 min**: An event the consumer can't process is set aside with the reason and an alert, without stopping the
  events behind it.
- [ ] **30 min**: A published, versioned event schema; a change that would break consumers fails the build.
- [ ] **30 min**: Metrics and tracing across loan-portal, the stream and the consumer: follow one change end to end, and
  see how far behind the consumer is.
- [ ] **20 min**: Update `architecture.md` for the stream and its consumer; review, build, merge.
- [ ] **10 min**: Log

**Done when:** a replayed consumer matches the original, a bad event is set aside without stopping the stream, and one
change can be traced end to end.

### LP-27 part 1: the public partner API
*Old Day 29.*

**Skills:** public API design, API keys, idempotency keys

**Where to work:** Desktop app for the spec and the contract. IntelliJ for the code and tests.

- [ ] **10 min**: Plan
- [ ] **30 min**: Write the LP-27 spec and stop for approval.
- [ ] **40 min**: A separate public contract, versioned on its own and generated the same way as the internal one
  (contract-first, ADR 0002).
- [ ] **50 min**: An API key for each broker, linked to one lender (LP-24): issued, rotated and revoked without a
  release, and stored only as a hash.
- [ ] **40 min**: An idempotency key on every request that creates something: a retry returns the first result and never
  creates a second application, even when two retries arrive at once.
- [ ] **10 min**: Log

**Done when:** a broker submits an application with its key, a retry creates nothing new, and a revoked key is refused.

### LP-27 part 2: pages, limits and versions
*Old Day 30.*

**Skills:** designing for traffic you haven't seen yet, API lifecycle, contract conformance

**Where to work:** IntelliJ for the code and tests. Desktop app for the review.

- [ ] **10 min**: Plan
- [ ] **40 min**: Every public list comes in pages with a maximum page size.
- [ ] **30 min**: Per-broker request limits, with a 429 that says when to try again.
- [ ] **20 min**: A support period for each version, and a warning on responses from a deprecated version.
- [ ] **40 min**: The build checks every public response against its contract (LP-16's idea, for this contract).
- [ ] **30 min**: README and `architecture.md` for the public contract; review, build, merge.
- [ ] **10 min**: Log

**Done when:** every list is paged, a deprecated version warns, and the build fails when a public response doesn't match
its contract.

## AI integration (outline)

Building AI features *into the product*: about 21 working days at 3 hours a day in the old plan, which counted
everything in the table. LP-12, LP-14 and LP-15 have moved to the other application, and most of LP-20 is in the
learning plan (Days 10 and 13). What is left for loan-portal is LP-13, LP-26, and the rest of LP-20: publishing benchmarks
without a release, and showing expenses from statements. The newer notes on models and frameworks are in the learning
plan, under "After this plan".

| Week           | Theme                                       | Builds                                                                                                                                                                                                                                                                                                                                                                                                                            | Backlog                    |
|----------------|---------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|----------------------------|
| Start (3 days) | Serviceability and versioned reference data | Affordability check: greater of declared and benchmark expenses, repayments at rate plus buffer, surplus and outcome (pass, fail, refer). Synthetic benchmark tables and the buffer as versioned data with effective dates, validated and published at runtime over Artemis: idempotent consumers, a dead-letter queue, and reconciliation that republishes when a service is behind. Each assessment records the version it used | LP-20                      |
| 1              | Structured extraction and classification    | Read uploaded payslips and bank statements into typed fields with a schema; categorise statement transactions into expenses; validate; a person confirms; flag mismatches with stated income and declared expenses. A source-agnostic transaction model, proven with a fake Open Banking source in the tests                                                                                                                      | LP-12 (needs LP-20)        |
| 2              | Retrieval (RAG)                             | Index a sample credit-policy document; assessors ask questions and get answers that cite the section, or "not covered"                                                                                                                                                                                                                                                                                                            | LP-13                      |
| 3              | Quality, safety and cost                    | Evaluation set and score in CI; prompt-injection tests using hostile text in uploaded documents; minimum personal data; tokens, cost and latency per request with a budget alert                                                                                                                                                                                                                                                  | LP-14, LP-15               |
| 4 (3 days)     | Metering and billing ledger                 | Usage events for each lender from every billable action and AI request (tokens in and out); live totals per lender per minute that stay correct with duplicate, late and out-of-order events; a double-entry ledger (entries never changed, corrections as new entries, balances from the entries, balanced to the cent); a daily check that usage and ledger agree; a load test at a target rate                                 | LP-26 (needs LP-24, LP-15) |

**Skills covered:** prompt and schema design, structured output, tool use, embeddings and retrieval, chunking,
grounding and citations, evaluation (test sets, scoring, regression), prompt-injection defence, data minimisation,
cost and latency tracking, model choice and fallback.

**Level 4 is done when:**
- LP-20 assesses an application with a benchmark version that was published at runtime, and the assessment shows which version it used;
- LP-12 and LP-13 work end to end in the app, with every model call in the audit log;
- an evaluation suite runs in CI and fails the build if quality drops below the threshold you set;
- a planted injection in an uploaded document is detected or neutralised, with a test proving it;
- you can say what each feature costs per request and how you'd keep that under a budget;
- LP-26 bills each lender from a ledger that balances to the cent, and its usage totals stay right with duplicate and late events;
- `docs/how-i-build-with-agents.md` has a section on building AI features, with one thing the model got wrong and how your checks caught it.

Synthetic test documents only: never real payslips or statements.

## Smaller items cut on 18 Dec 2026

- LP-3's number of repayments, total repayments, total interest and final repayment adjustment: already specified as part 2 of
  [LP-3](specs/LP-3-repayment-calculator/acceptance-criteria.md), not built.
- **30 min**: Before writing `spec`, compare GitHub Spec Kit's templates (the official `github/spec-kit` repository
  only) with `docs/specs/`: what its spec, plan and task templates and its "constitution" cover that yours don't, and
  what to borrow into `spec`. Use the feature prompt from your prompt lessons doc as the other input. Read only:
  don't install Spec Kit or any of its community extensions. (The `spec` skill has been written since.)
- **20 min**: Write `/start-day`, the partner of `/eod`: list the deny rules in effect (and stop if there are none, as in
  INC-21); git state and open pull requests; yesterday's open items from the log and the plan; today's tasks; and the
  past incidents that apply to them. Report only. Record it as a CHG.
- **20 min**: A Maven mirror. Flyway's parent POM declares five more repositories (Gradle's, an S3 bucket and two private
  feeds that answer 401), which Maven may search for Flyway's dependencies. Add `.mvn/settings.xml` mirroring every
  repository to Maven Central, used through `.mvn/maven.config` so CI uses it too, and check the build log no longer
  tries the others.
- On the MCP day: the Microburbs sandbox (see [integrations.md](integrations.md)), and GitHub issues from the backlog.
