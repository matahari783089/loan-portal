# LP-3 Repayment calculator: acceptance criteria

**Status:** Approved (Draft → Approved → Implemented). The status applies to all four files in this folder.
Related: [design.md](design.md) · [test-cases.md](test-cases.md) · [code.md](code.md) · backlog item LP-3.

## User story

As an applicant, I want to see what a loan will cost before I apply (the monthly repayment, the total I'll repay and
how much of that is interest), so that I can decide how much to borrow. The experience is modelled on bank home-loan
calculators: enter an amount, a term and an interest rate, and see the repayment straight away.

## Phasing

| Part (plan day) | Delivers                                                                           | Acceptance criteria               |
|-----------------|------------------------------------------------------------------------------------|-----------------------------------|
| Part 1 (Day 2)  | Monthly repayment, input validation, the API operation                             | AC-1 to AC-9, AC-15 (added later) |
| Part 2 (Day 6)  | Number of repayments, final repayment adjustment, total repayments, total interest | AC-10 to AC-14                    |

## Inputs and validation

| Input        | Rule                                                                                                                                                                                                          |
|--------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `amount`     | required, more than 0 dollars and at most $100,000,000.00, at most 2 decimal places. An estimate may be above the $500,000 a loan application allows; the upper limit only keeps the input bounded (see D-10) |
| `annualRate` | required, percent per year, 0 – 25 inclusive, at most 2 decimal places                                                                                                                                        |
| `termMonths` | required, whole number, 6 – 360 (same limits as loan applications)                                                                                                                                            |

The screen may show the term in years, as bank calculators do, but the API takes months.

## Acceptance criteria

**Part 1: monthly repayment**

- **AC-1** Given $25,000 at 6.5% p.a. over 48 months, when I request a repayment estimate, then the monthly
  repayment is $592.87.
- **AC-2** Given $300,000 at 6.59% p.a. over 360 months, then the monthly repayment is $1,914.00.
- **AC-3** Given an interest rate of 0%, then the monthly repayment is the amount divided by the term, rounded to
  cents: $10,000 over 12 months gives $833.33.
- **AC-4** Given an exact repayment that ends in a half cent or more, then it is rounded up to the next cent; below
  a half cent, it is rounded down.
- **AC-5** Given any missing input, then the response is 400 as a problem detail naming the field.
- **AC-6** Given an amount of 0 or less, then 400. Given $600,000, which is above the loan application limit, the
  estimate is still returned. Given an amount whose monthly repayment rounds to $0.00 ($1 over 360 months, or $0.01
  over 6 months), then 400 with a detail saying the amount is too small for the term. Given $100,000,000.00, the
  estimate is returned; given $100,000,000.01, then 400. *(Upper limit added 14 Dec 2026; it had none.)*
- **AC-7** Given a rate below 0 or above 25, then 400. Exactly 0 and 25 are accepted.
- **AC-8** Given a term below 6 or above 360, or not a whole number, then 400. Exactly 6 and 360 are accepted.
- **AC-9** Given an amount or rate with more than 2 decimal places, then 400.
- **AC-15** Given an amount or rate written with a huge exponent, such as `1E999999999`, then 400 at once: a short
  input never costs more than a moment of processing. *(Added 14 Dec 2026, after the security review.)*

**Part 2: totals and final repayment**

- **AC-10** Given any valid input, then the number of repayments equals `termMonths`.
- **AC-11** Given $25,000 at 6.5% over 48 months, then the final repayment is $593.09, total repayments are
  $28,457.98 and total interest is $3,457.98.
- **AC-12** Given 0% interest, then total interest is $0.00 and total repayments equal the amount exactly;
  $1,000 over 6 months is five repayments of $166.67 and a final repayment of $166.65.
- **AC-13** For every worked example, monthly repayment × (n − 1) + final repayment = total repayments, and total
  repayments − amount = total interest, to the cent.
- **AC-14** Given an amount that would be repaid before the last month, so the final repayment is zero or less
  ($100 at 0% over 360 months), then 400 with a detail saying the amount is too small for the term.

## Out of scope

- Weekly and fortnightly repayment frequency: backlog item LP-17
- Interest-only repayments: backlog item LP-18
- Extra repayments and their effect on term and interest
- Loan products with preset rates, and the comparison rate
- Linking an estimate to a loan application, or saving it
- Limiting how often one client may call the estimate (rate limiting): an API gateway concern, decided with LP-4
  (see design.md, Security and privacy)
