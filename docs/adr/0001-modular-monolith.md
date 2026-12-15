# 0001 Start as a modular monolith

**Status:** Accepted, 14 Dec 2026. Records a decision made on 11 Dec 2026, before ADRs were kept.

## Context

loan-portal handles one domain, loan applications, built by one developer working with AI agents. An application's
data must stay consistent: a status change, its history and (later) the outbox message announcing it belong in one
transaction. Some planned integrations are slow and callback-driven (DocuSign, property valuation, Open Banking); others
are quick lookups (ABN, title search). The project is also meant to show integration patterns met in practice:
microservices, messaging, retries and reconciliation.

## Options considered

1. **Microservices from the start**, one per feature (applications, assessment, repayments, documents). Shows the
   style everywhere, but every feature then pays for network calls, distributed data, separate deployments and
   eventual consistency, with one team and no load that needs it. Consistency across a status change and its history
   becomes a saga.
2. **A plain monolith** with no internal boundaries. Simplest now; but features would reach into each other's code,
   making a later extraction hard.
3. **A modular monolith**: one deployable, organised by feature packages with narrow interfaces, extracting a service
   only where there is a concrete reason.

## Decision

Option 3. The core application stays one deployable. A capability becomes a separate service only when at least one of
these holds, and the ADR that extracts it says which:

- it depends on a slow or unreliable third party whose failures and retries must not hold up the core;
- it needs to scale, deploy or fail independently of the core;
- it has a different security or data boundary (for example, it holds credentials the core should never see).

By this rule, e-signature, valuation and Open Banking are expected to become services (decided in ADR 0004);
ABN and title lookups stay adapters in the core.

## Consequences

- One transaction covers an application's changes; no sagas inside the core.
- One build, one deployment, one database for the core: simpler to run, test and debug.
- Features must keep to their packages and talk through services, or extraction later becomes hard. Reviews check it;
  an architecture test (for example ArchUnit) can enforce it once there are more features.
- The integration services bring the real distributed-systems work (messaging, idempotency, reconciliation) where it
  pays for itself, rather than everywhere.

## Caveats

Added 15 Dec 2026 (CHG-16), each from this ADR's own decision and consequences:

- **The module boundaries are only conventions.** "Features must keep to their packages and talk through services, or
  extraction later becomes hard", but nothing enforces it yet: `AGENTS.md` only says packages are by feature, then
  layer, so neither the build nor `/check-rules` catches one feature using another's repository or entity. Add the
  architecture test the consequences name once there is a second feature with its own data.
- **One deployable shares one fate.** The decision lists needing "to scale, deploy or fail independently of the core"
  as a reason to extract a service; until a capability is extracted, it scales, deploys and fails with everything else.
- **One database for the core.** It gives the single transaction the consequences rely on, and with it the chance to
  join or reference another feature's tables, which would make a later extraction harder; keep each feature's tables
  to itself.
