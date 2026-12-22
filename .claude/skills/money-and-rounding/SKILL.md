---
name: money-and-rounding
description: Use whenever code, tests, a spec or api.yml in loan-portal handles money, interest rates, repayments or any BigDecimal: amounts, rounding, scale, comparisons, decimal places in the API or the database. States the project's money rules and points to a reference of checked edge cases.
---

Money in loan-portal follows these rules (`AGENTS.md`, `docs/architecture.md` "Money", LP-3 D-2 to D-5 and D-10).
Before writing or reviewing money code, read [reference.md](reference.md): each edge case there was checked in jshell,
with the result it gives.

## Rules

1. **`BigDecimal`, never `double` or `float`,** anywhere: code, tests, test data and `api.yml` examples. Build a
   value from a string or an integer (`new BigDecimal("0.1")`, `BigDecimal.valueOf(12)`), never from a `double`.
2. **Dollars and cents:** an amount has at most 2 decimal places, checked in `api.yml` with `multipleOf: 0.01`
   (the project constraint `@MultipleOf`), and is returned with exactly 2 (`1000.00`, not `1000`). The repayment
   estimate does both; a loan application's amount doesn't yet, which is backlog item LP-22. The database column is
   `NUMERIC(12, 2)`. Rates are percentages with at most 2 decimal places (`6.50` is 6.5%).
3. **Full precision until the spec says to round:** intermediate results at `MathContext.DECIMAL128`; every
   `divide` passes a `MathContext` or a scale and rounding mode, or it throws for 1/3.
4. **Round only where the spec says, with the mode it names.** LP-3 rounds to cents `HALF_UP` (half away from
   zero), not `HALF_EVEN`: the monthly repayment once (D-2), and, in LP-3's part 2, not built yet, each month's
   interest (D-3). Every `setScale` names
   its rounding mode. `RoundingMode.UNNECESSARY` is for a value already validated to that scale, so a wrong value
   fails loudly instead of being rounded.
5. **The last payment absorbs the rounding difference,** so the payments add up to the amount exactly (backlog
   LP-3; LP-3 D-3, part 2, not built yet); a total is computed from the rounded parts, not rounded separately.
6. **Compare by value, check scale on purpose:** `compareTo` or `signum()` for amounts (`1.0` and `1.00` are not
   `equals`), `isEqualByComparingTo` in AssertJ; assert the scale too (`isEqualTo(new BigDecimal("592.87"))`) where the
   API must show 2 decimal places.
7. **Text output with `toPlainString()`,** never `toString()` after `stripTrailingZeros()` (`100` becomes `1E+2`).
8. **Every number in a request has an upper bound in `api.yml`,** and a constraint's own check must not cost more as
   the value's exponent grows (LP-3 D-10, INC-17): Bean Validation runs every constraint, even on a value `maximum`
   rejects, so a constraint never calls `remainder()` or `setScale` on the raw value.
9. **A new money rule goes in the spec first** (a `D-n` naming its ACs, with worked examples in `test-cases.md`),
   then the code; the `tests-from-acceptance-criteria` skill keeps the tests in step.

## Tests

- Expected values come from the spec's worked examples, written as strings with their scale.
- Cover the edge cases in [reference.md](reference.md) that the code can meet: half-way values, negatives, zero at
  other scales, values that round to zero, and the last payment absorbing the difference.
- Properties (`P-n`) over money, such as "the payments add up to the amount", use boundary values plus a seeded
  `Random` of string-built amounts (`AGENTS.md`, "Tests").
