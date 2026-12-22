# LP-3 Repayment calculator: acceptance criteria

**Status:** Approved (Draft → Approved → Implemented); the rewrite in EARS form, AC-16, AC-17 and properties
P-1 to P-7 approved on 22 Dec 2026. The status applies to all four files in this folder.
Related: [design.md](design.md) · [test-cases.md](test-cases.md) · [code.md](code.md) · backlog item LP-3.

## User story

As an applicant, I want to see what a loan will cost before I apply (the monthly repayment, the total I'll repay and
how much of that is interest), so that I can decide how much to borrow. The experience is modelled on bank home-loan
calculators: enter an amount, a term and an interest rate, and see the repayment straight away.

## Phasing

| Part (plan day)                                      | Delivers                                                                           | Acceptance criteria                      |
|------------------------------------------------------|------------------------------------------------------------------------------------|------------------------------------------|
| Part 1 (Day 2)                                       | Monthly repayment, input validation, the API operation                             | AC-1 to AC-9, AC-15, AC-16 (added later) |
| Part 2 (cut from the plan on 18 Dec 2026; not built) | Number of repayments, final repayment adjustment, total repayments, total interest | AC-10 to AC-14, AC-17 (added later)      |

## Inputs and validation

| Input        | Rule                                                                                                                                                                                                          |
|--------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `amount`     | required, more than 0 dollars and at most $100,000,000.00, at most 2 decimal places. An estimate may be above the $500,000 a loan application allows; the upper limit only keeps the input bounded (see D-10) |
| `annualRate` | required, percent per year, 0 – 25 inclusive, at most 2 decimal places                                                                                                                                        |
| `termMonths` | required, whole number, 6 – 360 (same limits as loan applications)                                                                                                                                            |

The screen may show the term in years, as bank calculators do, but the API takes months.

## Acceptance criteria

In EARS form, one behaviour each (rewritten 22 Dec 2026 without changing the behaviour, except where marked). The
figures for each case are in the worked examples and test cases in [test-cases.md](test-cases.md).

**Part 1: monthly repayment**

- **AC-1** When a client requests a repayment estimate with a valid amount, rate and term, the system shall return
  the monthly repayment of a principal and interest loan paid monthly in arrears.
- **AC-2** While the rate is above 0%, however small, the system shall calculate the monthly repayment with the
  repayment formula (D-1).
- **AC-3** While the rate is 0%, the system shall calculate the monthly repayment as the amount divided by the term.
- **AC-4** The system shall round the monthly repayment to cents: an exact repayment that ends in half a cent or more
  up, and one below half a cent down.
- **AC-5** If a required input is missing, then the system shall respond 400 with a problem detail naming the field.
- **AC-6** If the amount is less than $0.01 or more than $100,000,000.00, then the system shall respond 400 with a
  problem detail naming `amount`. *(Upper limit added 14 Dec 2026; it had none. Naming the field added 22 Dec
  2026, as D-7 and the tests already required.)*
- **AC-7** If the rate is below 0 or above 25, then the system shall respond 400 with a problem detail naming
  `annualRate`. *(Naming the field added 22 Dec 2026, as D-7 and the tests already required.)*
- **AC-8** If the term is not a whole number from 6 to 360, then the system shall respond 400 with a problem detail
  naming `termMonths`. *(Naming the field added 22 Dec 2026, as D-7 and the tests already required.)*
- **AC-9** If the amount or the rate has more than 2 decimal places, then the system shall respond 400 with a problem
  detail naming the field. *(Naming the field added 22 Dec 2026, as D-7 and the tests already required.)*
- **AC-15** If the amount or the rate is written with a huge exponent, such as `1E999999999`, then the system shall
  respond 400 at once. *(Added 14 Dec 2026, after the security review.)*
- **AC-16** If the monthly repayment rounds to $0.00, then the system shall respond 400 with a problem detail saying
  the amount is too small for the term. *(Split out of AC-6 on 22 Dec 2026.)*

**Part 2: totals and final repayment**

- **AC-10** When the system returns an estimate, it shall return the number of repayments, equal to `termMonths`.
- **AC-11** When the system returns an estimate, it shall return the final repayment: the balance left after the
  other repayments, with each month's interest rounded to cents, plus that month's interest (D-3).
- **AC-12** While the rate is 0%, the system shall return total repayments equal to the amount.
- **AC-13** The system shall return total repayments equal to the monthly repayment × (n − 1) + the final repayment.
- **AC-14** If the final repayment would be zero or less, then the system shall respond 400 with a problem detail
  saying the amount is too small for the term.
- **AC-17** The system shall return total interest equal to total repayments − the amount. *(Split out of AC-13 on 22
  Dec 2026.)*

## Out of scope

- Weekly and fortnightly repayment frequency: backlog item LP-17
- Interest-only repayments: backlog item LP-18
- Extra repayments and their effect on term and interest
- Loan products with preset rates, and the comparison rate
- Linking an estimate to a loan application, or saving it
- Limiting how often one client may call the estimate (rate limiting): an API gateway concern, decided with LP-4
  (see design.md, Security and privacy)
