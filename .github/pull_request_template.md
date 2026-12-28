<!-- Title: the ticket number, then what changed, e.g. "LP-3: Add repayment calculator". Delete what doesn't apply. -->

## What and why

## Kind of change

- [ ] New feature: the spec was approved and committed before the code
- [ ] Behaviour change: the spec and the code change together
- [ ] Fix with no change of intent: a regression test names the acceptance criterion it protects
- [ ] Documents only
- [ ] Tooling, build or AI configuration

## Checks

- [ ] The spec's four files agree: criteria, design, test cases, code
- [ ] `architecture.md`, and an ADR for a significant decision
- [ ] `CHANGELOG.md`
- [ ] Any exception to a best practice that the user confirmed is recorded
- [ ] `docs/ai-incident.md`: an INC row for an agent's mistake that could have done real damage, a CHG row for an AI configuration change
- [ ] All tests run in IntelliJ, and the `Build` workflow passes
- [ ] Reviewed: the rules before each commit, and the code if code or configuration changed
- [ ] `git status --short` shows nothing left out, and no file holds a secret or personal details

## Not done, or not tested
