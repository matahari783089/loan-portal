# LP-20 Serviceability, part 1, the applicant's financial details: acceptance criteria

**Status:** Implemented on 29 Dec 2026, approved by the user on 29 Dec 2026 (Draft → Approved → Implemented). The status applies to all four files in this folder.
Related: [design.md](design.md) · [test-cases.md](test-cases.md) · [code.md](code.md) · backlog item LP-20.

Part 1 of LP-20 records what the applicant declares. Part 2 (Day 13) uses it to check that they can afford the loan, and
extends this spec. The scope below follows the user's answers on 29 Dec 2026: one applicant; an endpoint of its own; not
needed for submitting; the roles that read and update an application today; each amount with the frequency it was
declared with; and copied when an application is reinstated.

## User story

As a lending officer, I want to record the applicant's income and employment, living expenses, commitments, assets and
household on their application, so that the lender can check they can afford the repayments, and an assessor can see what
was declared.

## Access

| Endpoint                                          | Lending officer | Assessor | Manager | Read-only |
|---------------------------------------------------|-----------------|----------|---------|-----------|
| `GET /api/loanApplications/{id}/financialDetails` | yes             | yes      | yes     | yes       |
| `PUT /api/loanApplications/{id}/financialDetails` | yes             | no       | no      | no        |

## Inputs and validation

An **amount** is in dollars, from 0.01 to 100,000,000.00, with at most 2 decimal places. A **frequency** is `WEEKLY`,
`FORTNIGHTLY`, `MONTHLY` or `YEARLY`. Every field is required. A list holds 0 to 20 entries: an empty list declares that
there are none, so a list can't be left out by mistake.

| Field                  | Type    | Required | Rules                                                                                                                 |
|------------------------|---------|----------|-----------------------------------------------------------------------------------------------------------------------|
| `household.adults`     | integer | Yes      | 1 to 10; the applicant and every other adult living with them                                                         |
| `household.dependants` | integer | Yes      | 0 to 20                                                                                                               |
| `household.region`     | enum    | Yes      | `NSW`, `VIC`, `QLD`, `WA`, `SA`, `TAS`, `ACT`, `NT`                                                                   |
| `employment`           | enum    | Yes      | The applicant's main work: `FULL_TIME`, `PART_TIME`, `CASUAL`, `CONTRACTOR`, `SELF_EMPLOYED`, `NOT_EMPLOYED`          |
| `incomes[]`            | list    | Yes      | The applicant's income only, before tax                                                                               |
| `incomes[].type`       | enum    | Yes      | `SALARY`, `SELF_EMPLOYMENT`, `RENTAL`, `INVESTMENT`, `GOVERNMENT_BENEFIT`, `OTHER`                                    |
| `incomes[].amount`     | number  | Yes      | An amount                                                                                                             |
| `incomes[].frequency`  | enum    | Yes      | A frequency                                                                                                           |
| `expenses[]`           | list    | Yes      | The whole household's living expenses; loan and card repayments go under commitments                                  |
| `expenses[].type`      | enum    | Yes      | `RENT`, `GROCERIES`, `UTILITIES`, `TRANSPORT`, `INSURANCE`, `HEALTH`, `EDUCATION`, `CHILDCARE`, `RECREATION`, `OTHER` |
| `expenses[].amount`    | number  | Yes      | An amount                                                                                                             |
| `expenses[].frequency` | enum    | Yes      | A frequency                                                                                                           |
| `loans[]`              | list    | Yes      | Commitments: the applicant's other loans, not the one applied for                                                     |
| `loans[].type`         | enum    | Yes      | `HOME_LOAN`, `INVESTMENT_LOAN`, `CAR_LOAN`, `PERSONAL_LOAN`, `STUDENT_LOAN`, `OTHER`                                  |
| `loans[].balance`      | number  | Yes      | An amount: what is still owed                                                                                         |
| `loans[].repayment`    | number  | Yes      | An amount: each repayment                                                                                             |
| `loans[].frequency`    | enum    | Yes      | A frequency: how often the repayment is made                                                                          |
| `creditCards[]`        | list    | Yes      | Commitments: the applicant's credit cards                                                                             |
| `creditCards[].limit`  | number  | Yes      | An amount: the card's limit, not what is owed on it                                                                   |
| `assets[]`             | list    | Yes      | What the applicant owns                                                                                               |
| `assets[].type`        | enum    | Yes      | `SAVINGS`, `PROPERTY`, `VEHICLE`, `SHARES`, `SUPERANNUATION`, `OTHER`                                                 |
| `assets[].value`       | number  | Yes      | An amount: what it is worth                                                                                           |

## Acceptance criteria

**Recording**

- **AC-1** When a lending officer records financial details for a Draft that has none, the system shall store them and
  answer 201 with the details stored.
- **AC-2** When a lending officer records financial details for a Draft that already has them, the system shall replace
  all of them and answer 200 with the details stored.
- **AC-3** If financial details are recorded for an application that isn't a Draft, then the system shall reject them with
  409 as a problem detail naming its current status, and change nothing.
- **AC-4** If financial details are recorded for an application that doesn't exist, then the system shall answer 404 as a
  problem detail.
- **AC-5** When financial details are recorded, the system shall count it as a change to the application, so the 30 days
  before a Draft expires start again (LP-2 AC-28).
- **AC-6** If the application is changed by someone else while financial details are being recorded, then the system shall
  apply only one of the two changes, and reject the other with 409.
- **AC-7** When a Draft is submitted, the system shall submit it whether or not it has financial details, as today.

**Validation**

- **AC-8** If a required field is missing, then the system shall reject the request with 400 as a problem detail naming
  the field.
- **AC-9** If an amount is less than 0.01, more than 100,000,000.00 or has more than 2 decimal places, then the system
  shall reject the request with 400 as a problem detail naming the field and the rule.
- **AC-10** If the number of adults or dependants is outside its limits, then the system shall reject the request with 400
  as a problem detail naming the field and the rule.
- **AC-11** If a list has more than 20 entries, then the system shall reject the request with 400 as a problem detail
  naming the list and saying it may have at most 20 entries.
- **AC-12** If a field has a value its list of values doesn't include, then the system shall reject the request with 400
  as a problem detail naming the field.
- **AC-13** If a list has a `null` entry, then the system shall reject the request with 400 as a problem detail naming
  the list.
- **AC-22** If a whole-number field is sent with a decimal point, such as `2.5` adults, then the system shall reject the
  request with 400 as a problem detail naming the field. (Behaviour change: today a loan application's `termMonths` of
  `48.5` is accepted as 48; it is refused too.)
- **AC-23** If the body of a request to any endpoint is larger than 64 KB (65,536 bytes), then the system shall reject it
  with 413 as a problem detail naming the limit, without reading the rest of it. (Behaviour change: today no endpoint has
  a limit.)

**Reading**

- **AC-14** When an application's financial details are read, the system shall return them, each list in the order it was
  recorded, whatever the application's status.
- **AC-15** The system shall return every amount with exactly 2 decimal places.
- **AC-16** If an application has no financial details when they are read, then the system shall answer 404 as a problem
  detail saying that none are recorded.
- **AC-17** If the application doesn't exist when its financial details are read, then the system shall answer 404 as a
  problem detail naming the application.

**Access and privacy**

- **AC-18** The system shall allow only the roles in the "Access" table to use each endpoint, and answer every other
  caller as LP-4 does (AC-1, AC-2 and AC-4 there).
- **AC-19** The system shall never write a figure, or any other value from the financial details, to its log.

**Reinstating**

- **AC-20** When a Withdrawn application is reinstated, the system shall copy its financial details to the new Draft, and
  leave the original's as they were. (Extends LP-2 AC-17.)
- **AC-21** When a Withdrawn application without financial details is reinstated, the system shall create the new Draft
  without any.

## Out of scope

- The affordability calculation, including converting each amount to a month and the benchmark: LP-20 part 2 (Day 13).
- Income tax: incomes are recorded before tax, as declared, and no tax is worked out or stored here. Part 2 works it out
  from all the incomes together, with tax rates versioned like the benchmark, so each result shows the rates it used.
- Making financial details a condition of `SUBMIT` or `APPROVE`: part 2 decides it.
- More than one applicant on an application, and the income of the other adults in the household: not planned.
- The employer's name and how long the applicant has worked there: collected only when a feature needs them.
- Marking a loan or card that the new loan will pay off: not planned.
- Checking declared figures against documents: LP-20 after the MVP.
- Who changed which figure, before and after: LP-4 part 3 (Day 17).
- The application's own amount, which still accepts more than 2 decimal places: LP-22.
- A limit on how many requests a caller may send: left to a gateway (`architecture.md`, "Security", Abuse).
- Deleting financial details on their own.
- Changing part of the details: a `PUT` replaces them all.
