# LP-3 Repayment calculator: design

Each design item names the acceptance criteria it serves. Status and phasing: see
[acceptance-criteria.md](acceptance-criteria.md).

## Calculation

- **D-1 Repayment formula** (AC-1, AC-2, AC-3). Principal and interest, paid monthly, in arrears. Monthly rate
  `r = annualRate / 100 / 12`. Exact repayment `= amount × r × (1 + r)^n / ((1 + r)^n − 1)`, where `n` is the term
  in months. At 0% the exact repayment is `amount / n`; any rate above 0, however small, uses the formula.
- **D-2 Rounding the repayment** (AC-4). The monthly repayment is the exact repayment rounded to cents, `HALF_UP`.
- **D-3 Schedule and final repayment** (AC-10, AC-11, AC-12, AC-13). For each month, interest = `balance × r` rounded
  to cents `HALF_UP`; balance = balance + interest − repayment. The final repayment is whatever clears the loan:
  remaining balance plus that month's interest. It can be lower or higher than the regular repayment. Total
  repayments = monthly repayment × (n − 1) + final repayment. Total interest = total repayments − amount.
- **D-4 Amount too small for the term** (AC-6, AC-14). Because the repayment is rounded, a very small amount over a
  long term either rounds the repayment to $0.00 ($1 over 360 months) or repays the loan before the last month,
  leaving a final repayment of zero or less ($100 at 0% over 360 months: 359 × $0.28 = $100.52). Both are rejected
  as invalid input. Day 2 can only check the $0.00 case; the final-repayment case needs the Day 5 schedule.
- **D-5 Precision** (all). All money is `BigDecimal`. Intermediate results keep full precision (at least
  `MathContext.DECIMAL128`); rounding happens only in D-2 and D-3. No `double` or `float`, anywhere, including tests.

## API

- **D-6 Operation** (AC-1 to AC-14). New operation in `api.yml`; the calculation has no side effects and stores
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

- **D-7 Errors** (AC-5 to AC-9, AC-14). 400 as `application/problem+json`, like the rest of the API, naming the field
  or saying the amount is too small for the term. All the limits in the inputs table go into `api.yml`, so the
  generated code validates them before the controller runs. Ranges use `minimum` and `maximum`. "At most 2 decimal
  places" uses the standard `multipleOf: 0.01`, which the generator doesn't turn into validation by itself: a project
  constraint `@MultipleOf` (in `com.example.loanportal.validation`, reusable by any feature) and a small override of
  the generator's Bean Validation template add it wherever `api.yml` has `multipleOf`. The too-small checks (D-4)
  depend on more than one input, so they stay business rules in the service.
- **D-8 Phasing the contract** (AC-10 to AC-13). The response defines all fields from Day 2, so the contract doesn't
  change on Day 5. Until Day 5, `numberOfRepayments`, `finalRepayment`, `totalRepayments` and `totalInterest` are
  optional and left out of the response; on Day 5 they become required.

## Code structure

- **D-9 Package** (all). A new feature package `com.example.loanportal.repayment`, with a calculator service and a
  controller implementing the generated interface, following the existing layering.

## Notes

**Comparing with a bank calculator** (worked example W-2 in [test-cases.md](test-cases.md)): it shows a $1,914
monthly repayment, which matches, and totals of $689,039 and $389,039. Ours are about $4 lower because it multiplies
one repayment by the number of months, while D-3 adds up the actual schedule with the final repayment adjustment.
This difference is expected, not a bug.
