# LP-3 Repayment calculator: test cases

Each test case names the acceptance criterion it proves, and each test's display name starts with its feature and
test case ID (e.g. `LP-3 TC-1.1 …`). Status and phasing: see [acceptance-criteria.md](acceptance-criteria.md).

## Worked examples

Calculated with the rules in [design.md](design.md) (D-1 to D-3), independently of the implementation, with exact
decimal arithmetic. Test cases refer to them by W-number.

| #    |         Amount | Rate % | Months |   Exact repayment |       Monthly |         Final | Total repayments | Total interest | Shows                                                                   |
|------|---------------:|-------:|-------:|------------------:|--------------:|--------------:|-----------------:|---------------:|-------------------------------------------------------------------------|
| W-1  |      25,000.00 |   6.50 |     48 |        592.873823 |        592.87 |        593.09 |        28,457.98 |       3,457.98 | the plan's example; rounds down                                         |
| W-2  |     300,000.00 |   6.59 |    360 |      1,913.995371 |      1,914.00 |      1,908.80 |       689,034.80 |     389,034.80 | a bank calculator's scenario; rounds up                                 |
| W-3  |      10,000.00 |   0.00 |     12 |        833.333333 |        833.33 |        833.37 |        10,000.00 |           0.00 | 0% rate; final repayment higher                                         |
| W-4  |       1,000.00 |   0.00 |      6 |        166.666667 |        166.67 |        166.65 |         1,000.00 |           0.00 | minimum term; final repayment lower                                     |
| W-5  |       1,000.00 |   5.00 |      6 |        169.105644 |        169.11 |        169.09 |         1,014.64 |          14.64 | small loan, short term                                                  |
| W-6  |     500,000.00 |  25.00 |    360 |     10,422.893180 |     10,422.89 |     10,640.35 |     3,752,457.86 |   3,252,457.86 | maximum rate and term; a small rounding gap grows to $217               |
| W-7  |     100,000.00 |   0.01 |    360 |        278.195810 |        278.20 |        276.68 |       100,150.48 |         150.48 | tiny non-zero rate (must not take the 0% path)                          |
| W-8  |     600,000.00 |   6.59 |    360 |      3,827.990742 |      3,827.99 |      3,828.92 |     1,378,077.33 |     778,077.33 | above the loan application limit, still estimated                       |
| W-9  |          50.00 |   0.00 |      6 |          8.333333 |          8.33 |          8.35 |            50.00 |           0.00 | small amount that still works                                           |
| W-10 | 100,000,000.00 |   0.00 |      8 | 12,500,000.000000 | 12,500,000.00 | 12,500,000.00 |   100,000,000.00 |           0.00 | maximum amount (AC-6)                                                   |
| W-11 |         100.20 |   0.00 |      8 |         12.525000 |         12.53 |         12.49 |           100.20 |           0.00 | exactly half a cent: `HALF_UP` rounds up (`HALF_EVEN` would give 12.52) |

## Properties

Rules that hold for every valid input (added 22 Dec 2026). Each is tested in plain JUnit on boundary values (amount
0.01, 1.00, 500,000.00 and 100,000,000.00; rate 0, 0.01, 24.99 and 25; term 6, 7, 359 and 360) plus a few hundred
inputs from a `Random` with a fixed seed. In P-2 to P-4, an amount rejected as too small for the term (AC-16) counts
as a monthly repayment of $0.00, which it rounded to.

| ID  | AC           | Property                                                                                                                            |
|-----|--------------|-------------------------------------------------------------------------------------------------------------------------------------|
| P-1 | AC-4, AC-16  | The monthly repayment has exactly 2 decimal places and is more than $0.00, or the amount is rejected as too small for the term      |
| P-2 | AC-1, AC-4   | A larger amount, at the same rate and term, never gives a smaller monthly repayment                                                 |
| P-3 | AC-2, AC-3   | A higher rate, for the same amount and term, never gives a smaller monthly repayment, so no rate gives less than 0% does            |
| P-4 | AC-2, AC-3   | A longer term, for the same amount and rate, never gives a larger monthly repayment                                                 |
| P-5 | AC-3, AC-4   | At 0%, the monthly repayment × the term differs from the amount by at most half a cent × the term                                   |
| P-6 | AC-13, AC-17 | Part 2, not built: total repayments = monthly repayment × (n − 1) + final repayment, and total interest = total repayments − amount |
| P-7 | AC-12, AC-17 | Part 2, not built: at 0%, total repayments equal the amount and total interest is $0.00                                             |

"The final repayment never exceeds the monthly repayment" is not a property: the final repayment absorbs the
rounding in either direction (D-3), so it is higher in W-1, W-3, W-6, W-8 and W-9.

## Part 1: monthly repayment

Level: **calc** = calculator unit test; **web** = `@WebMvcTest` against the endpoint; **unit** = another plain unit
test, such as the `@MultipleOf` validator.

| ID      | AC    | Level     | Input                                                                  | Expected                                                                                              |
|---------|-------|-----------|------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|
| TC-1.1  | AC-1  | calc      | W-1                                                                    | monthly 592.87                                                                                        |
| TC-2.1  | AC-2  | calc      | W-2                                                                    | monthly 1,914.00                                                                                      |
| TC-3.1  | AC-3  | calc      | W-3                                                                    | monthly 833.33                                                                                        |
| TC-3.2  | AC-3  | calc      | W-4                                                                    | monthly 166.67                                                                                        |
| TC-3.3  | AC-3  | calc      | W-9                                                                    | monthly 8.33                                                                                          |
| TC-4.1  | AC-4  | calc      | W-1 (exact 592.8738)                                                   | rounded down to 592.87                                                                                |
| TC-4.2  | AC-4  | calc      | W-2 (exact 1,913.9954)                                                 | rounded up to 1,914.00                                                                                |
| TC-4.3  | AC-4  | calc      | W-5, W-6, W-7, W-8                                                     | monthly as in the worked examples; W-7 uses the formula, not the 0% path                              |
| TC-4.4  | AC-4  | calc      | W-11 (exact 12.525)                                                    | rounded up to 12.53, not to the even 12.52                                                            |
| TC-5.1  | AC-5  | web       | `amount` missing                                                       | 400 problem detail naming `amount`                                                                    |
| TC-5.2  | AC-5  | web       | `annualRate` missing                                                   | 400 problem detail naming `annualRate`                                                                |
| TC-5.3  | AC-5  | web       | `termMonths` missing                                                   | 400 problem detail naming `termMonths`                                                                |
| TC-6.1  | AC-6  | web       | amount 0                                                               | 400 naming `amount`                                                                                   |
| TC-6.2  | AC-6  | web       | amount −1.00                                                           | 400 naming `amount`                                                                                   |
| TC-6.3  | AC-6  | web       | W-8 (600,000.00)                                                       | 200, monthly 3,827.99                                                                                 |
| TC-6.6  | AC-6  | web       | W-10 (100,000,000.00)                                                  | 200, monthly 12,500,000.00                                                                            |
| TC-6.7  | AC-6  | web       | amount 100,000,000.01                                                  | 400 naming `amount`                                                                                   |
| TC-7.1  | AC-7  | web       | rate −0.01                                                             | 400 naming `annualRate`                                                                               |
| TC-7.2  | AC-7  | web       | rate 25.01                                                             | 400 naming `annualRate`                                                                               |
| TC-7.3  | AC-7  | web       | W-3 (rate 0)                                                           | 200                                                                                                   |
| TC-7.4  | AC-7  | web       | W-6 (rate 25)                                                          | 200                                                                                                   |
| TC-8.1  | AC-8  | web       | term 5                                                                 | 400 naming `termMonths`                                                                               |
| TC-8.2  | AC-8  | web       | term 361                                                               | 400 naming `termMonths`                                                                               |
| TC-8.3  | AC-8  | web       | term 12.5                                                              | 400 naming `termMonths`                                                                               |
| TC-8.4  | AC-8  | web       | W-4 (term 6)                                                           | 200                                                                                                   |
| TC-8.5  | AC-8  | web       | W-2 (term 360)                                                         | 200                                                                                                   |
| TC-9.1  | AC-9  | web       | amount 100.001                                                         | 400 naming `amount`                                                                                   |
| TC-9.2  | AC-9  | web       | rate 6.505                                                             | 400 naming `annualRate`                                                                               |
| TC-9.3  | AC-9  | unit      | `@MultipleOf("0.01")` on 100, 100.1, 100.00, 100.001, 6.505            | first three accepted, last two rejected; a missing value is left to the required check                |
| TC-9.4  | AC-9  | unit      | `@MultipleOf("0.05")` on 0.10, 0.15, 20, −0.35, 0, 0.12, 0.051         | first five accepted, last two rejected                                                                |
| TC-15.1 | AC-15 | web       | amount `1E999999999`                                                   | 400 within 5 seconds                                                                                  |
| TC-15.2 | AC-15 | web       | rate `1E999999999`                                                     | 400 within 5 seconds                                                                                  |
| TC-15.3 | AC-15 | unit      | `@MultipleOf("0.01")` on `1E999999999`, `-1E999999999`, `1E-999999999` | first two accepted (whole numbers; the range check rejects them), last rejected; each within a second |
| TC-16.1 | AC-16 | calc, web | 1.00 at 0% over 360 (was TC-6.4)                                       | 400, detail says too small for the term                                                               |
| TC-16.2 | AC-16 | calc, web | 0.01 at 0% over 6 (was TC-6.5)                                         | 400, detail says too small for the term                                                               |

## Part 2: totals and final repayment (not built)

| ID      | AC    | Level | Input                 | Expected                                                                                                        |
|---------|-------|-------|-----------------------|-----------------------------------------------------------------------------------------------------------------|
| TC-10.1 | AC-10 | calc  | W-1 to W-11           | number of repayments = term                                                                                     |
| TC-11.1 | AC-11 | calc  | W-1                   | final 593.09, total repayments 28,457.98, total interest 3,457.98                                               |
| TC-12.1 | AC-12 | calc  | W-4                   | five repayments of 166.67, final 166.65, total repayments 1,000.00, interest 0.00                               |
| TC-12.2 | AC-12 | calc  | W-3, W-9              | total repayments equal the amount, interest 0.00                                                                |
| TC-13.1 | AC-13 | calc  | W-1 to W-11           | final and total repayments as in the worked examples; total repayments = monthly × (n − 1) + final, to the cent |
| TC-17.1 | AC-17 | calc  | W-1 to W-11           | total interest as in the worked examples; total interest = total repayments − amount, to the cent               |
| TC-14.1 | AC-14 | web   | 100.00 at 0% over 360 | 400, detail says too small for the term                                                                         |
