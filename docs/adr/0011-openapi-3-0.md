# 0011 The API contract uses OpenAPI 3.0, not 3.1

**Status:** Accepted, 28 Dec 2026, at your request. Supersedes one part of
[ADR 0002](0002-contract-first-api.md)'s decision, the OpenAPI version; the rest of ADR 0002 stands.

## Context

All the API's interfaces and DTOs are generated from `api.yml`, which was written as OpenAPI 3.1.0. The generator's
README, for the version the project uses, lists "3.0, 3.1 (beta support)"
([openapi-generator 7.27.0](https://github.com/OpenAPITools/openapi-generator/blob/v7.27.0/README.md), checked
28 Dec 2026; the current README says the same). So every generated class rested on support its authors call beta.

The contract used one 3.1 feature: a description next to a `$ref`, on `fromStatus` in the status history.

## Options considered

1. **Stay on 3.1.** The newer version, with full JSON Schema. A beta gap could show as wrong code with no error, and
   nothing in the contract needs 3.1.
2. **Move to 3.0.** Listed without the beta label. Loses 3.1's schema features, none of which is needed today.

## Decision

Option 2: `api.yml` declares OpenAPI 3.0.4, the latest 3.0 version. The description on `fromStatus` stays, with its
`$ref` wrapped in `allOf`.

Evidence, 28 Dec 2026: the generated Java files are identical before and after, apart from the generation dates.

## Consequences

- Clients see the same API: no path, field, limit or response changed.
- New schemas use 3.0's forms: `nullable: true` rather than `type: [string, 'null']`, `enum` with one value rather
  than `const`, and `allOf` around a `$ref` that needs a description.
- Look at 3.1 again when a feature needs it, or when the generator's README drops the beta label. Then compare the
  generated code before and after, as was done here.

## Caveats

- **Text next to a `$ref` is silently dropped.** In 3.0, a Reference Object "cannot be extended with additional
  properties, and any properties added SHALL be ignored" ([OpenAPI
  3.0.4](https://spec.openapis.org/oas/v3.0.4.html#reference-object)). The generator gave no warning when this was
  tried; only the comment changed. Look for it when reviewing a change to `api.yml`.
- **3.0's schemas are not full JSON Schema.** They are "an extended subset" of an older draft ([OpenAPI
  3.0.4](https://spec.openapis.org/oas/v3.0.4.html#schema-object)), so a JSON Schema validator or an example from a
  3.1 document may not fit as it is.
