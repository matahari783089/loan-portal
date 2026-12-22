# LP-3 Repayment calculator: code

Implementation notes: the task list, then which classes implement which design items, changes from the design made
during coding and why, known limitations, and anything a reviewer should look at. Keep it short; git and the pull
requests hold the history.

## Tasks

Each small enough for one agent session. Tests come before code.

- [x] 1. Add the operation and response schema to `api.yml` (D-6, D-7, D-8); regenerate.
- [x] 2. Failing parameterised tests: calculator tests TC-1.1 to TC-4.3, web tests TC-5.1 to TC-9.2, validator test
  TC-9.3.
- [x] 3. Calculator service in `com.example.loanportal.repayment` (D-1, D-2, D-4, D-5, D-9), then the controller
  implementing the generated interface.
- [x] 4. Update the README API table and `CHANGELOG.md`.
- [x] Security fix (14 Dec): amount upper limit and constant-cost `@MultipleOf` (D-10) with TC-6.6, TC-6.7, TC-9.4
  and TC-15.1 to TC-15.3.
- [x] Review fixes (14 Dec): error details name the field (D-7) with TC-6.1 to TC-9.2 checking them; W-11 and
  TC-4.4 pin `HALF_UP` rounding (D-2).
- [ ] Part 2: schedule and totals (D-3, D-4) with TC-10.1 to TC-14.1 and TC-17.1. Cut from the plan on 18 Dec 2026.
- [x] EARS rewrite (22 Dec), after the spec change was approved: rename the tests TC-6.4 and TC-6.5 to TC-16.1 and
  TC-16.2 (with the Postman requests and the exception's Javadoc), and write properties P-1 to P-5 as plain JUnit
  tests in `RepaymentCalculatorPropertiesTest`. P-6 and P-7 wait for part 2.

## Implementation notes

**Part 1 (11 Dec 2026): monthly repayment, AC-1 to AC-9.**

| Design                | Where                                                                                                                                                                                |
|-----------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| D-1, D-2, D-5         | `repayment/service/RepaymentCalculator`: `DECIMAL128` throughout, one `HALF_UP` rounding to cents; the 0% path is chosen with `signum()`, so `0` and `0.00` both take it             |
| D-4 (rounds to $0.00) | `RepaymentCalculator` throws `repayment/exception/AmountTooSmallForTermException` (400)                                                                                              |
| D-6, D-8              | `api.yml` operation and `RepaymentEstimate` schema; `repayment/controller/RepaymentEstimateController` echoes `amount` and `annualRate` with scale 2                                 |
| D-7                   | Ranges from `minimum`/`maximum`; decimal places from `multipleOf` through `validation/MultipleOf` and the template override `src/main/openapi-templates/beanValidationCore.mustache` |
| D-9                   | Package `com.example.loanportal.repayment`, by layer                                                                                                                                 |

Changes made during coding:

- **`useSpringBuiltInValidation=true`** in the generator config. With `@Validated` on the generated interfaces,
  invalid query parameters failed with `ConstraintViolationException`, a 500. Without it, Spring MVC's own method
  validation returns a 400 problem detail. Request bodies use `@Valid` and are not affected.
- **`spring.jackson.default-property-inclusion=non_null`**, so the part 2 fields are left out rather than sent as
  `null` (D-8). Global, but every other response field is required.
- **Web tests use the real calculator** (`@Import`), not a mock: several web cases expect computed values.
- **The template is under `src/main/openapi-templates/`**, not `src/main/resources/`, so it isn't packaged into the
  jar.

**Security fix (14 Dec 2026): AC-6 upper limit, AC-15, D-10.**

| Design             | Where                                                                                                                                                                                                                                            |
|--------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| D-10 limit         | `api.yml`: `maximum: 100000000` on `amount`                                                                                                                                                                                                      |
| D-10 constant cost | `validation/MultipleOfValidator`: strips trailing zeros, then checks divisibility of the digits with `BigInteger.modPow`; no `remainder()`. Checked against `remainder()` on 200,000 random values and steps before the change, with no mismatch |

Known limitations:

- A range or decimal-places error has the generic detail "Validation failure" and doesn't name the field. The spec
  only requires 400 there (AC-6 to AC-9); a missing parameter (AC-5) is named. *(No longer holds: fixed in the
  14 Dec review fixes below, and AC-6 to AC-9 require the field to be named since 22 Dec 2026.)*
- The template override must be compared with the generator's original on every generator upgrade.

For the reviewer: check that no `double` or `float` appears, including in tests (D-5), and that the expected values in
`RepaymentCalculatorTest` match the worked examples in `test-cases.md`.

**Review fixes (14 Dec 2026): from the line-by-line review of PR #7.**

| Finding                                                                                                              | Fix                                                                                                                                                                                                                                                                                                                                                |
|----------------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Range and decimal-place errors said only "Validation failure", against D-7; TC-6.1 to TC-9.2 checked only the status | `error/ApiExceptionHandler` (a `@RestControllerAdvice` extending `ResponseEntityExceptionHandler`) builds the detail from the violated constraints, e.g. `Invalid request parameters: amount must be at least 0.01`; the tests check the detail. A `messages.properties` override was tried first and had no effect with Spring Boot's own handler |
| No worked example landed on half a cent, so `HALF_EVEN` would have passed every test                                 | W-11 ($100.20 at 0% over 8 months, exact 12.525) and TC-4.4 expect 12.53                                                                                                                                                                                                                                                                           |
