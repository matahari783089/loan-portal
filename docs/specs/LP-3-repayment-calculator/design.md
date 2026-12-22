# LP-3 Repayment calculator: design

Each design item names the acceptance criteria it serves. Status and phasing: see
[acceptance-criteria.md](acceptance-criteria.md).

## Context and fit

The calculator is a feature package inside the core application, the modular monolith described in
[docs/architecture.md](../../architecture.md) ([ADR 0001](../../adr/0001-modular-monolith.md)). It is a pure
calculation: no database, no other feature, no external system, so nothing pushes it towards a service of its own.
Like every endpoint, it is defined in `api.yml` first ([ADR 0002](../../adr/0002-contract-first-api.md)) and reports
errors as problem details. Later features build on it: repayment frequency (LP-17), interest-only (LP-18) and the
serviceability check (LP-20), which uses the same formula at a buffered rate.

## Calculation

- **D-1 Repayment formula** (AC-1, AC-2, AC-3). Principal and interest, paid monthly, in arrears. Monthly rate
  `r = annualRate / 100 / 12`. Exact repayment `= amount × r × (1 + r)^n / ((1 + r)^n − 1)`, where `n` is the term
  in months. At 0% the exact repayment is `amount / n`; any rate above 0, however small, uses the formula.
- **D-2 Rounding the repayment** (AC-4). The monthly repayment is the exact repayment rounded to cents, `HALF_UP`.
- **D-3 Schedule and final repayment** (AC-10 to AC-13, AC-17). For each month, interest = `balance × r` rounded
  to cents `HALF_UP`; balance = balance + interest − repayment. The final repayment is whatever clears the loan:
  remaining balance plus that month's interest. It can be lower or higher than the regular repayment. Total
  repayments = monthly repayment × (n − 1) + final repayment. Total interest = total repayments − amount.
- **D-4 Amount too small for the term** (AC-14, AC-16). Because the repayment is rounded, a very small amount over a
  long term either rounds the repayment to $0.00 ($1 over 360 months) or repays the loan before the last month,
  leaving a final repayment of zero or less ($100 at 0% over 360 months: 359 × $0.28 = $100.52). Both are rejected
  as invalid input. Part 1 can only check the $0.00 case; the final-repayment case needs the part 2 schedule.
- **D-5 Precision** (all). All money is `BigDecimal`. Intermediate results keep full precision (at least
  `MathContext.DECIMAL128`); rounding happens only in D-2 and D-3. No `double` or `float`, anywhere, including tests.

## API

- **D-6 Operation** (AC-1 to AC-17). New operation in `api.yml`; the calculation has no side effects and stores
  nothing.

  ```
  GET /api/repaymentEstimates?amount=25000&annualRate=6.5&termMonths=48
  ```

  200 response:

  ```json
  {
    "amount": 25000.00,
    "annualRate": 6.50,
    "termMonths": 48,
    "monthlyRepayment": 592.87,
    "numberOfRepayments": 48,
    "finalRepayment": 593.09,
    "totalRepayments": 28457.98,
    "totalInterest": 3457.98
  }
  ```

- **D-7 Errors** (AC-5 to AC-9, AC-14, AC-16). 400 as `application/problem+json`, like the rest of the API,
  naming the field or saying the amount is too small for the term. All the limits in the inputs table go into
  `api.yml`, so the generated code validates them before the controller runs. Ranges use `minimum` and `maximum`.
  "At most 2 decimal places" uses the standard `multipleOf: 0.01`, which the generator doesn't turn into validation
  by itself: a project constraint `@MultipleOf` (in `com.example.loanportal.validation`, reusable by any feature) and
  a small override of the generator's Bean Validation template add it wherever `api.yml` has `multipleOf`. The
  too-small checks (D-4) depend on more than one input, so they stay business rules in the service.
- **D-8 Phasing the contract** (AC-10 to AC-13, AC-17). The response defines all fields from part 1, so the
  contract doesn't change in part 2. Until part 2, `numberOfRepayments`, `finalRepayment`, `totalRepayments` and
  `totalInterest` are optional and left out of the response; in part 2 they become required.

- **D-10 Bounded inputs** (AC-6, AC-15). Every number has an upper limit in `api.yml`, so the work a request causes is
  bounded. The amount had none; it now stops at $100,000,000.00, far above any home loan, so no real estimate is
  refused. A limit alone isn't enough: Bean Validation runs every constraint on a value, including `@MultipleOf` on a
  value that `maximum` will reject, and `BigDecimal.remainder()` expands `1E999999999` to a billion digits (about
  0.6 seconds for `1E1000000`, growing with the exponent, so minutes for a 12-character parameter). `@MultipleOf`
  therefore decides with modular arithmetic on the value's digits and exponent, at a cost that doesn't depend on the
  exponent. Found in the 14 Dec security review (INC-17).

## Code structure

- **D-9 Package** (all). A new feature package `com.example.loanportal.repayment`, with a calculator service and a
  controller implementing the generated interface, following the existing layering.

## Security and privacy

- **Who may call it:** anyone, without signing in. The estimate uses no personal data and stores nothing, and bank
  calculators are public too. This is a deliberate exception: when LP-4 adds authentication, every other endpoint
  requires it, and this one stays open. LP-4 must keep it on an explicit allow list rather than open by default.
- **Personal data:** none. The inputs are three numbers; nothing identifies the person asking.
- **Input limits and abuse:** every input is bounded (D-10), and a short input can't cause a long calculation
  (AC-15). Because the endpoint is public, one client could still call it very often. Rate limiting belongs to the
  API gateway or reverse proxy in front of the application, not to this feature; decided with LP-4 and out of scope
  here.
- **Logging and audit:** nothing to audit, because nothing is stored and no one is identified. An ordinary
  out-of-range value is a user mistake, but input like `1E999999999` is suspicious, and
  [docs/security-operations.md](../../security-operations.md) lists validation failures on suspicious input as a
  security event. Logging them waits for the security event logging planned there; not done yet.

## Data

Nothing is stored. The response echoes the inputs and the result; no cookies or session.

## Non-functional

- **Performance:** one calculation is a few `BigDecimal` operations; the part 2 schedule adds at most 360 iterations.
  No caching is needed.
- **Availability:** no dependencies, so it is available whenever the application is.
- **Observability:** the standard request metrics and logs; no feature-specific metrics.

## Notes

**Comparing with a bank calculator** (worked example W-2 in [test-cases.md](test-cases.md)): it shows a $1,914
monthly repayment, which matches, and totals of $689,039 and $389,039. Ours are about $4 lower because it multiplies
one repayment by the number of months, while D-3 adds up the actual schedule with the final repayment adjustment.
This difference is expected, not a bug.
