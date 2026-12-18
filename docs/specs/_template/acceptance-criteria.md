# LP-n <Feature name>: acceptance criteria

**Status:** Draft (Draft → Approved → Implemented). The status applies to all four files in this folder.
Related: [design.md](design.md) · [test-cases.md](test-cases.md) · [code.md](code.md) · backlog item LP-n.

## User story

As <a role from LP-4: lending officer, assessor, manager, or another system with the read-only role>, I want
<something>, so that <the business reason>.

## Inputs and validation

<!-- Every field: type, required or optional, limits (every number and string has an upper bound in api.yml), and the
     rule that rejects it. Dates: say which time zone "today" is in (INC-37). -->

| Field     | Type     | Required | Rules     |
|-----------|----------|----------|-----------|
| `<field>` | `<type>` | Yes      | `<rules>` |

## Acceptance criteria

<!-- EARS, one behaviour each: "When <trigger>, the system shall <response>"; "While <state>, ..."; "If <unwanted
     condition>, then the system shall ..."; "Where <optional feature>, ..."; or "The system shall ..." for a rule
     that always holds. Mark a change to existing behaviour "(Behaviour change: today ...)". -->

- **AC-1** When <trigger>, the system shall <response>.
- **AC-2** If <unwanted condition>, then the system shall <response> with <status code> as a problem detail naming
  <the field or rule>.

## Out of scope

<!-- What this feature doesn't do, and the backlog item that does it, if any. Nothing listed here gets built. -->

- <Item>: <LP-n, or "not planned">.
