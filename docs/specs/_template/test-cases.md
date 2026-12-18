# LP-n <Feature name>: test cases

Each test case names its acceptance criterion; a test's display name starts with its TC ID. Status: see
[acceptance-criteria.md](acceptance-criteria.md).

## Worked examples

<!-- Concrete inputs and the exact expected outputs, worked by hand. Money to the cent, with the rounding. -->

| ID  | Input     | Expected     | Shows     |
|-----|-----------|--------------|-----------|
| W-1 | `<input>` | `<expected>` | `<shows>` |

## Properties

<!-- Rules that hold for every valid input, tested in plain JUnit: boundary values plus seeded random inputs, or
     every reachable case where the cases are finite (AGENTS.md, "Tests"). Write "None" with a reason if there are
     none. -->

| ID  | AC   | Property     |
|-----|------|--------------|
| P-1 | AC-1 | `<property>` |

## Test cases

| ID     | AC   | Given     | When     | Then     |
|--------|------|-----------|----------|----------|
| TC-1.1 | AC-1 | `<given>` | `<when>` | `<then>` |
