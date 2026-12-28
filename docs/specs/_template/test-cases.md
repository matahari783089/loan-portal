# LP-n <Feature name>: test cases

Each test case names its acceptance criterion; a test's display name starts with its feature and TC ID. Status: see
[acceptance-criteria.md](acceptance-criteria.md).

## Worked examples

<!-- Concrete inputs and the exact expected outputs, worked by hand. Money to the cent, with the rounding. -->

| ID  | Input     | Expected     | Shows     |
|-----|-----------|--------------|-----------|
| W-1 | `<input>` | `<expected>` | `<shows>` |

## Properties (not built)

<!-- Rules that hold for every valid input, tested in plain JUnit: boundary values plus seeded random inputs, or
     every reachable case where the cases are finite (AGENTS.md, "Tests"). Write "None" with a reason if there are
     none. -->

| ID  | AC   | Property     |
|-----|------|--------------|
| P-1 | AC-1 | `<property>` |

<!-- Take "(not built)" out of a heading once its tests are written; for a feature built in parts, write "not built" in
     each remaining row instead. scripts/check-traceability.jsh reads both (CHG-38). -->

## Test cases (not built)

| ID     | AC   | Given     | When     | Then     |
|--------|------|-----------|----------|----------|
| TC-1.1 | AC-1 | `<given>` | `<when>` | `<then>` |
