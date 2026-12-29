# LP-20 Serviceability, part 1, the applicant's financial details: design

Each design item names the acceptance criteria it serves. Status: see
[acceptance-criteria.md](acceptance-criteria.md).

## Context and fit

Part of the core, in the existing `loan` package ([architecture](../../architecture.md), "Building blocks"): financial
details have no meaning without their application, and they follow its status. Part 2 adds the check, on top of the
`repayment` package's calculator.

- [ADR 0002](../../adr/0002-contract-first-api.md): the contract first, with the value rules in it.
- [ADR 0009](../../adr/0009-entities-reference-by-id.md): decides how the entities refer to each other (D-2).
- No new ADR: nothing here changes the architecture's style, database, messaging or security approach.
- `docs/architecture.md` changes in this pull request: the `loan` package's responsibility, "Personal data and privacy"
  (financial data is now stored), "Persistence" (the first relations, inside an aggregate), "API" (a `null` list entry
  and a fraction in a whole-number field are refused) and "Security", Abuse (the limit on a body's size, D-13), the root package's row (the size
  filter), and "Runtime: how a request flows" (the 413 after the role check).
- Other specs: LP-4's "Access" table gains the two endpoints, because every endpoint not in it is refused, and its
  "Roles" table says the read-only role reads financial details too; LP-2's AC-17 and D-8 gain a note that financial
  details are copied.

Incidents that apply: INC-17 (every number bounded, and a check whose cost doesn't grow), INC-23 (a 400 names the field
and the rule, and the tests check it), INC-29 (what happens to data nobody finishes: it expires with its Draft), INC-31
(`api.yml` is task 1).

## API

Tag `FinancialDetails`, so its own generated interface and controller.

| Method and path                                   | Request            | Answers                                                                                   |
|---------------------------------------------------|--------------------|-------------------------------------------------------------------------------------------|
| `PUT /api/loanApplications/{id}/financialDetails` | `FinancialDetails` | 201 (first time) or 200 (replaced), with `FinancialDetails`; 400, 401, 403, 404, 409, 413 |
| `GET /api/loanApplications/{id}/financialDetails` | none               | 200 `FinancialDetails`; 401, 403, 404                                                     |

One schema, `FinancialDetails`, serves the request and the response, since the system adds nothing to what was declared.
Its parts are `Household`, `Income`, `Expense`, `ExistingLoan`, `CreditCard` and `Asset`, and its enums `Region`,
`Employment`, `IncomeType`, `ExpenseType`, `ExistingLoanType`, `AssetType` and `PaymentFrequency`. A `Money` schema holds
the amount rule once: `minimum: 0.01`, `maximum: 100000000`, `multipleOf: 0.01`. Every list has `maxItems: 20`.
The existing operations that take a body (creating and updating an application, performing an action) gain the 413 answer
too (D-13).

```json
{
  "household": { "adults": 2, "dependants": 1, "region": "NSW" },
  "employment": "FULL_TIME",
  "incomes": [ { "type": "SALARY", "amount": 3500.00, "frequency": "FORTNIGHTLY" } ],
  "expenses": [ { "type": "GROCERIES", "amount": 280.50, "frequency": "WEEKLY" } ],
  "loans": [ { "type": "CAR_LOAN", "balance": 12000.00, "repayment": 410.35, "frequency": "MONTHLY" } ],
  "creditCards": [ { "limit": 5000.00 } ],
  "assets": [ { "type": "SAVINGS", "value": 18250.75 } ]
}
```

## Decisions

- **D-1 A resource of its own** (AC-1, AC-2, AC-16, AC-17). The details are read and replaced as a whole at their own
  path, so the application's requests and responses don't change. A `PUT` that creates them answers 201 and one that
  replaces them 200, as [RFC 9110, section 9.3.4](https://www.rfc-editor.org/rfc/rfc9110.html#section-9.3.4) requires.
  Reading none is a 404 with its own text, "Loan application 1 has no financial details", so it can't be mistaken for an
  application that doesn't exist.
- **D-2 An aggregate beside the application** (AC-1, AC-2, AC-14). `FinancialDetails` is an entity with its own ID and a
  unique `loanApplicationId` column, not a relation from `LoanApplication`. A one-to-one relation from the application
  can't be lazy without bytecode enhancement, because Hibernate "cannot know whether the association is null or not"
  (Hibernate ORM 7.4 user guide,
  [Associations](https://github.com/hibernate/hibernate-orm/blob/7.4/documentation/src/main/asciidoc/userguide/chapters/domain/associations.adoc),
  checked 29 Dec 2026), so the list of applications would run one more query per application: the N+1 ADR 0009 is there to
  prevent. The five lists are parts the details own: each is created and deleted only through them, means nothing alone
  and has at most 20 entries, so each is a lazy two-way relation with cascade and orphan removal, as ADR 0009 says.
  Entries are read in ID order, which is the order they were recorded in.
- **D-3 Only while a Draft, and never against a concurrent change** (AC-3, AC-5, AC-6). A `FinancialDetailsService`
  loads the application, refuses any status but Draft with the existing `LoanApplicationNotEditableException`, sets the
  application's `lastChangedAt`, and flushes that before it touches the details. The flush raises the application's
  `@Version`, so if someone else submitted or changed the application meanwhile, this request fails with the existing 409
  before it writes any detail. Without the flush, two first recordings at once would both insert, and the loser would
  break the unique constraint: a 500 instead of a 409.
- **D-4 The order of the checks** (AC-3, AC-4, AC-8 to AC-13, AC-18, AC-22, AC-23). Token (401), role (403), body size (413),
  content (400),
  application exists (404), application is a Draft (409): the same order as `PUT /api/loanApplications/{id}`.
- **D-5 Money** (AC-9, AC-15). `BigDecimal` throughout, stored as `NUMERIC(12, 2)`. The entity sets each amount to scale 2
  with `RoundingMode.UNNECESSARY`: validation has already refused a finer amount, so nothing is ever rounded, and a value
  that slipped through would fail loudly. It also makes the answer to a `PUT` show `1000.00` for a `1000` sent, as a later
  `GET` does.
- **D-6 Loans and credit cards as two lists** (AC-8, AC-9). A loan has a balance and a repayment; a card has only its
  limit. One list of commitments would need rules such as "a limit only for a card" in code; two lists keep every rule in
  `api.yml`, as `AGENTS.md` asks.
- **D-7 Frequency kept as declared** (AC-1, AC-14). Each regular amount is stored with the frequency the applicant gave,
  so an assessor can compare it with a payslip or a bill. Part 2 decides how to convert it, and how to round.
  Incomes are before tax: tax depends on all of them together and on rates that change each year, so a figure stored here
  would go out of date. Part 2 works it out.
- **D-8 A list left out is refused, not taken as empty** (AC-8). By default the generator starts a required list as an
  empty one, so `@NotNull` never sees that it was missing. The option `containerDefaultToNull` leaves it `null`. Checked
  on 29 Dec 2026 by generating both ways with 7.29.0. It applies to every generated list, so task 1 checks that the
  existing responses that hold lists (the available actions) don't change.
- **D-9 A `null` entry is refused** (AC-13). The generated `List<@Valid Income>` accepts `[null]`, which would be a
  `NullPointerException` and a 500. Jackson's default null handling for a list's contents is set to fail, in a
  `JsonMapperBuilderCustomizer` bean, and the existing handler for an unreadable body answers 400 naming the list. Checked
  on 29 Dec 2026 in a throwaway copy of the running app with a stub endpoint: `"incomes": [null]` answered 500 without the
  setting, and 400 "Invalid request content: incomes has a value that isn't allowed" with it. No request that exists today
  holds a list.
- **D-10 Errors that name the entry** (AC-8 to AC-13). `ApiExceptionHandler` already names the field and the rule, such
  as "incomes[0].amount must be at least 0.01". Its text for `@Size` says "characters"; for a list it will say "must have
  at most 20 entries". A value outside an enum is found while the body is read, where the existing handler gives the path
  without the position: `incomes.frequency`.
- **D-11 Reinstating copies them** (AC-20, AC-21). `LoanApplicationService` asks `FinancialDetailsService` to copy the
  details to the new Draft, in the transaction that reinstates it. The copy has its own rows, so changing the Draft never
  changes the original.
- **D-12 Whole numbers are not cut** (AC-22). Jackson reads `2.5` into an integer field as 2, so the system would store a
  figure nobody declared. `spring.jackson.deserialization.accept-float-as-int=false` refuses it, with the existing 400
  naming the field; `2.0` is refused too. Checked in the same running copy. It holds for every request body, so an
  application's `termMonths` of `48.5` becomes a 400 as well.
- **D-13 A limit on a body's size** (AC-23). A filter in the root package refuses a body larger than
  `loanportal.max-request-body` (`64KB`) with a 413 problem detail. OWASP's API Security Top 10 2023, API4
  ([Unrestricted Resource Consumption](https://owasp.org/API-Security/editions/2023/en/0xa4-unrestricted-resource-consumption/)),
  recommends such a maximum. It is needed now because a list longer than 20 entries is refused only after it has been read
  and checked: on 29 Dec 2026, in the running copy, 80,001 invalid entries (1.4 MB) took 3 seconds and got an 11 MB answer.
  The largest valid financial details, 100 entries, are far smaller than 64 KB, and TC-23.3 checks it. Spring Boot's own
  settings limit only forms and multipart uploads, not JSON (its configuration metadata, checked the same day).
  - The filter runs in the security chain after the role check, so a caller without access still gets a 401 or 403.
  - A `Content-Length` above the limit is refused at once. A body without one (chunked) is read only up to the limit plus
    one byte, then refused, or handed on if it fits.

## Status flow

No statuses of its own. The details can be changed only while the application is a Draft and read in every status; LP-2's
[status flow](../LP-2-assessment-workflow/design.md#status-flow) is unchanged.

## Dates and times

No dates in the details. `lastChangedAt` is an instant from the injected `Clock`, stored in UTC as today.

## Security and privacy

- **Who may call it:** the "Access" table, as two rules in `SecurityConfiguration`. Like the application itself, reading
  is open to the read-only role; LP-29 plans to export the financial details to that role too.
- **Personal data:** the most sensitive data in the system so far. It is kept to what part 2's check and the assessor
  need: no employer, no account or card numbers, no lender names, no free text. It appears only in these two endpoints'
  answers, never in a log, an error's text, the audit log or the list of applications. Synthetic data only
  (`architecture.md`, "Constraints").
- **Input limits and abuse:** every number is bounded, every other value is an enum, and each list holds at most 20
  entries, so a valid request is at most 100 small rows. A body
  is at most 64 KB on every endpoint (D-13).
- **Logging and audit:** one INFO line per recording, with the application's ID and whether the details were recorded or
  replaced. A refused caller is already in the audit log (LP-4 AC-20, AC-21). Changes to the figures aren't audited until
  LP-4 part 3 (Day 17), like changes to the application's other details.

## Data

Migration `V4__financial_details.sql`, for H2 and PostgreSQL. It only adds tables, so existing applications have no
financial details.

| Table                   | Holds                                                                                                         |
|-------------------------|---------------------------------------------------------------------------------------------------------------|
| `financial_details`     | `id`, `loan_application_id` (unique, foreign key), `adults`, `dependants`, `region`, `employment`             |
| `financial_income`      | `id`, `financial_details_id` (foreign key, indexed), `type`, `amount`, `frequency`                            |
| `financial_expense`     | `id`, `financial_details_id` (foreign key, indexed), `type`, `amount`, `frequency`                            |
| `financial_loan`        | `id`, `financial_details_id` (foreign key, indexed), `type`, `balance`, `repayment`, `frequency`              |
| `financial_credit_card` | `id`, `financial_details_id` (foreign key, indexed), `credit_limit` (`limit` is a reserved word in SQL)       |
| `financial_asset`       | `id`, `financial_details_id` (foreign key, indexed), `type`, `asset_value` (`value` is a reserved word in H2) |

Every column is `NOT NULL`; amounts are `NUMERIC(12, 2)`, which holds the largest amount allowed. Replacing the details
deletes the old rows. Otherwise they are kept as long as their application; how long that is gets decided on Day 24, and
LP-2 already leaves an expired application's data in place until then.

## Non-functional

- **Performance:** reading runs at most 7 queries, whatever the number of entries: the application, the details and one
  for each list. The list of applications runs none of them (D-2).
- **Availability and resilience:** no external calls.
- **Observability:** the log line above; nothing else is needed yet.
