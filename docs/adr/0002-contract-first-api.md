# 0002 Contract-first API from OpenAPI

**Status:** Accepted, 14 Dec 2026. Records a decision made when the project was imported (8 Dec 2026).

## Context

The API will have several clients: the Angular screens (LP-10), Postman collections, other services, and AI agents
writing code against it. Clients need a reliable description of every operation, its limits and its errors. With
code-first (annotations, then a generated spec), the description follows the code and drifts unnoticed; agents in
particular tend to change behaviour without updating documentation.

## Options considered

1. **Code-first:** write controllers, generate the OpenAPI document from annotations (springdoc).
2. **Contract-first:** write `api.yml` first; generate Java interfaces and DTOs from it on every build.
3. **Hand-written both,** kept in step by review.

## Decision

Option 2. `src/main/resources/api.yml` (OpenAPI 3.1) is the source of truth. `openapi-generator-maven-plugin` (the
`spring` generator, `interfaceOnly`) generates the interfaces and DTOs; controllers implement the interfaces and
declare no mappings. Value rules (ranges, lengths, `multipleOf`) are written in the contract and become Bean Validation
annotations. Errors are RFC 9457 problem details, mapped to Spring's `ProblemDetail`.

## Consequences

- A controller that doesn't match the contract fails to compile, so the contract can't silently fall behind.
- Every API change starts in `api.yml`, which is reviewable on its own; `AGENTS.md` makes it a rule.
- Generated code is never edited. Where the generator falls short, the fix goes in its configuration or a template
  override (`@MultipleOf`, LP-3 D-7), which must be checked on every generator upgrade.
- Responses are not yet checked against the contract at runtime; LP-16 adds conformance tests.

## Caveats

Added 15 Dec 2026 (CHG-16):

- **A generated interface nobody implements still compiles.** Each tag in `api.yml` becomes its own interface, so a
  new tag's operations are missing from the running API until a controller implements them, with no build error
  (LP-2 task 2 shipped `LoanApplicationActionsApi` ahead of its controller in task 3). The web tests are the check.
- **OpenAPI 3.1 support is undocumented.** `api.yml` is 3.1.0, but openapi-generator's
  [roadmap](https://openapi-generator.tech/docs/roadmap/) and
  [generator FAQ](https://openapi-generator.tech/docs/faq-generators) state no support level for 3.1, and its
  [release notes](https://github.com/OpenAPITools/openapi-generator/releases) still list 3.1 fixes (7.27.0: an OAS 3.1
  typed map read as a free-form object). Check the generated code when using a 3.1-only feature, and on every
  generator upgrade, together with the `@MultipleOf` template override.
  *Added on 28 Dec 2026, correcting the first sentence:* the support is documented, as beta: the generator's
  [README](https://github.com/OpenAPITools/openapi-generator#11---compatibility) lists "3.1 (beta support)".
  `api.yml` therefore moved to 3.0 the same day: [ADR 0011](0011-openapi-3-0.md) supersedes "(OpenAPI 3.1)" in the
  decision above.
- **The contract describes requests better than responses.** Responses aren't checked against `api.yml` at runtime
  until LP-16's conformance tests.
