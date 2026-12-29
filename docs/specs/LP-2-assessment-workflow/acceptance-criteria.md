# LP-2 Assessment workflow: acceptance criteria

**Status:** Implemented (Draft → Approved → Implemented); the status history through the API (AC-32, AC-33, D-18,
TC-32.1 to TC-33.1, task 5) was added on 18 Dec 2026, and the list filtered by status, newest first (AC-34 to AC-37,
D-19, P-7, TC-34.1 to TC-37.1, task 6) on 22 Dec 2026; D-19 was revised that day, with the user's approval, to use
one query for both lists, and AC-37 makes the list newest first, at the user's request; and business dates in the
lender's time zone (AC-38, AC-39, D-13 and D-16 revised, D-20 and ADR 0007, TC-28.8, TC-38.1 to TC-39.1, task 7),
added on 22 Dec 2026 for INC-37 and approved by the user that day, with the expiry job at 03:00
rather than the plan's 02:00 and AC-39's startup check, both at the user's request; TC-38.4 and TC-38.5, which keep
dates on the `Clock` and the JVM in UTC, were added that day at the user's request. The status applies to all four
files in this folder. Related:
[design.md](design.md) · [test-cases.md](test-cases.md) · [code.md](code.md) · backlog item LP-2.

## User story

As an applicant, an assessor or the lender's back office, I want every loan application to move through clear
statuses by named actions, from the applicant's first draft to a settled loan, so that everyone knows where an
application is, what can happen next and what is still blocking it, and no application can skip a step or move twice.

## Statuses

| Status          | Meaning                                                                                                       | Final |
|-----------------|---------------------------------------------------------------------------------------------------------------|-------|
| Draft           | Being prepared by the applicant; can be changed                                                               | no    |
| Submitted       | Sent for assessment; can no longer be changed                                                                 | no    |
| In assessment   | An assessor has picked it up and is assessing it                                                              | no    |
| Credit approved | The assessor approved it; the contract still has to be sent                                                   | no    |
| Contract sent   | The contract is with the borrower to sign                                                                     | no    |
| Contract signed | The borrower signed; the loan still has to be booked and funded                                               | no    |
| On hold         | Paused, for example during a fraud review, while waiting for documents, or because booking in the host failed | no    |
| Settled         | The loan is funded                                                                                            | yes   |
| Declined        | The assessor declined it                                                                                      | yes   |
| Withdrawn       | The applicant withdrew it; if it was submitted first, it can be reinstated as a new Draft                     | no    |
| Expired         | Reinstated, or a Draft or Withdrawn application nobody changed for 30 days; left out of lists                 | yes   |

## Actions

| Action                       | From                                                                      | To                                        | Role      | Reason                  |
|------------------------------|---------------------------------------------------------------------------|-------------------------------------------|-----------|-------------------------|
| `SUBMIT`                     | Draft                                                                     | Submitted                                 | Applicant | none                    |
| `START_ASSESSMENT`           | Submitted                                                                 | In assessment                             | Assessor  | none                    |
| `APPROVE`                    | In assessment                                                             | Credit approved                           | Assessor  | none                    |
| `DECLINE`                    | In assessment                                                             | Declined                                  | Assessor  | required                |
| `SEND_CONTRACT`              | Credit approved                                                           | Contract sent                             | Assessor  | none                    |
| `RECORD_SIGNATURE`           | Contract sent                                                             | Contract signed                           | Assessor  | none; evidence required |
| `RECORD_CONTRACT_NOT_SIGNED` | Contract sent                                                             | Credit approved                           | Assessor  | required                |
| `PUT_ON_HOLD`                | Submitted, In assessment, Credit approved, Contract sent, Contract signed | On hold                                   | Assessor  | required                |
| `RELEASE_HOLD`               | On hold                                                                   | the status before the hold                | Assessor  | none                    |
| `RECORD_SETTLEMENT`          | Contract signed                                                           | Settled                                   | Assessor  | none                    |
| `WITHDRAW`                   | Draft to Contract signed, On hold                                         | Withdrawn                                 | Applicant | optional                |
| `REINSTATE`                  | Withdrawn, if it was submitted before it was withdrawn                    | Expired, and a new Draft with its details | Applicant | none                    |
| `EXPIRE`                     | Draft or Withdrawn, unchanged for 30 days                                 | Expired                                   | System    | none                    |

Sending the contract, recording the signature or its absence, and recording settlement are done by a person until
e-signature (LP-8) and core banking (LP-19) replace them with events, recorded with the System role. LP-19 also puts
applications on hold when booking fails. Roles are recorded, not enforced, until LP-4.

An applicant who no longer wants an application withdraws it. If it had been submitted, they can reinstate it while
it is Withdrawn: that makes a new Draft with the same details, which they can change and submit, and the Withdrawn
one expires at once. A Draft or Withdrawn application nobody changes for 30 days (one setting for both) expires.
Expired applications are no longer listed and can't be reinstated. Only the daily expiry job does `EXPIRE`, so it
isn't offered to users or accepted through the API.

An action may also have **conditions**: rules about the application's data that must hold before the action is
allowed, such as "a credit check less than 90 days old" for `APPROVE` (LP-23). Other features add them; LP-2 provides
the mechanism and shows them. There are none yet.

## Inputs and validation

| Input               | Rule                                                                                                                                                                                        |
|---------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `action`            | required, one of the actions above                                                                                                                                                          |
| `reasonCode`        | required for `DECLINE`, `RECORD_CONTRACT_NOT_SIGNED` and `PUT_ON_HOLD`; optional for `WITHDRAW`; not accepted for other actions; must be one of the codes that action accepts (design D-10) |
| `reasonText`        | at most 500 characters; required when `reasonCode` is `OTHER`                                                                                                                               |
| `signedOn`          | required for `RECORD_SIGNATURE`, not accepted otherwise: a date, not in the future and not before the contract was sent                                                                     |
| `documentReference` | required for `RECORD_SIGNATURE`, not accepted otherwise: 1 to 100 characters identifying the signed contract                                                                                |
| `status` (list)     | optional, on the list of loan applications: one of the statuses above, written as in the API (`SUBMITTED`, `IN_ASSESSMENT`, ...)                                                            |

## Acceptance criteria

**Creating and changing an application**

- **AC-1** When an applicant creates an application, the system shall save it as Draft. (Behaviour change: today a
  new application is Submitted.)
- **AC-2** While an application is a Draft, the system shall accept changes to its details.
- **AC-3** If an application that isn't a Draft is changed, then the system shall reject the change with 409 as a
  problem detail naming its current status. (Behaviour change: today only Submitted applications can be changed.)
- **AC-4** The system shall apply the same field rules to a Draft as to any application: required fields must be
  filled in; optional fields may be empty.

**Moving an application**

- **AC-5** When the applicant submits a Draft, the system shall change it to Submitted.
- **AC-6** When an assessor picks up a Submitted application with the Start assessment action, the system shall
  change it to In assessment, so others can see it is being worked on.
- **AC-7** When an assessor approves an application in assessment and every condition of `APPROVE` is met, the
  system shall change it to Credit approved.
- **AC-8** If any condition of an action isn't met, then the system shall reject the action with 409 as a problem
  detail naming each unmet condition and why it isn't met.
- **AC-9** When an assessor declines an application in assessment, with a decline reason, the system shall change
  it to Declined.
- **AC-10** When sending the contract is recorded for a Credit approved application, the system shall change it to
  Contract sent.
- **AC-11** When the borrower's signature is recorded for an application whose contract was sent, with the date it
  was signed and a reference to the signed contract, the system shall change it to Contract signed and keep that
  evidence.
- **AC-12** When the borrower declining to sign or the contract expiring is recorded for an application whose
  contract was sent, the system shall change it back to Credit approved, so the contract can be sent again.
- **AC-13** When a hold is recorded, with a reason, for an application that is Submitted, In assessment, Credit
  approved, Contract sent or Contract signed, the system shall change it to On hold.
- **AC-14** When the hold is released, the system shall return the application to the status it had before the hold.
- **AC-15** When settlement is recorded for a Contract signed application, the system shall change it to Settled.
- **AC-16** When the applicant withdraws an application that is Draft, Submitted, In assessment, Credit approved,
  Contract sent, Contract signed or On hold, the system shall change it to Withdrawn, with a reason if one is given.
- **AC-17** When the applicant reinstates a Withdrawn application that was submitted before it was withdrawn, the
  system shall create a new Draft with the same details, linked to the original, and change the original to Expired.
  (Since LP-20, AC-20: the original's financial details are copied too.)

**Rules for every action**

- **AC-18** If an action isn't allowed from the application's current status, then the system shall reject it with
  409 as a problem detail naming the action, the current status and the actions available now. (Since LP-4 part 2,
  AC-18: actions the caller's role may not perform are left out.)
- **AC-19** If an action is repeated (the application's latest status change was made by the same action), then the
  system shall answer 200 with the application as it is (for `REINSTATE`, the Draft it made) and change nothing.
- **AC-20** The system shall never change the status of a Settled, Declined or Expired application.
- **AC-21** If two actions on the same application arrive at the same time, then the system shall apply only one,
  and reject the other with 409.
- **AC-22** When a user asks which actions are available for an application, the system shall list every action its
  current status allows, except `EXPIRE`, with the action's role, the reason codes it accepts, and each of its
  conditions shown as met or not met with why; an action is available only when all its conditions are met.
  (Since LP-4 part 2, AC-18: actions the caller's role may not perform are left out.)
- **AC-23** If an action's reason is missing, has a code the action doesn't accept, is `OTHER` without text, or has
  text longer than 500 characters, then the system shall reject it with 400 as a problem detail naming the field and
  the rule.
- **AC-24** If the signature is recorded without the date signed or the document reference, or with a date in the
  future or before the contract was sent, then the system shall reject it with 400 as a problem detail naming the
  field and the rule.
- **AC-25** When an application's status changes, the system shall record the status before and after, the action,
  the role that made it, the reason code and text if any, the signature evidence if any, and when.
- **AC-26** If the application doesn't exist, then the system shall answer 404 for any action or list of actions.
  (LP-4 extends this: an application that belongs to another applicant is also a 404, so its existence isn't
  revealed.)

**Expiring Drafts**

- **AC-28** When a Draft or Withdrawn application has not been changed for 30 days (one setting for both), the
  system shall change it to Expired, with the System role, the next time the daily expiry job runs. A status change
  counts as a change.
- **AC-29** If `EXPIRE` is asked for through the API, then the system shall reject it with 400 as a problem detail
  naming `action`.
- **AC-30** If the applicant reinstates a Withdrawn application that was never submitted, then the system shall
  reject it with 409 as a problem detail saying it was never submitted.
- **AC-31** The system shall leave Expired applications out of the list of loan applications; reading one by its ID
  still answers, for support and audit.

**Status history** (Behaviour change: today the history is only stored; moved in from "Out of scope" on 18 Dec 2026)

- **AC-32** When an application's status history is read, the system shall return every status change recorded for
  it (AC-25), newest first, each with the status before and after, the action, the role, the reason code and text if
  any, the signature evidence if any, and when it was made, in UTC; for an application in any status, Expired
  included. (Since LP-4 part 2, AC-16 and AC-17: each change also names who made it, `changedBy`.)
- **AC-33** If the application whose status history is read doesn't exist, then the system shall answer 404 as a
  problem detail.

**The list filtered by status** (Behaviour change: today the list can't be filtered; added on 22 Dec 2026, for the
assessor's work queue in LP-10)

- **AC-34** When the list of loan applications is read with a status, the system shall return only the applications
  in that status, in the same order as the list without one.
- **AC-35** If the list of loan applications is read with a status that isn't one of the statuses, then the system
  shall reject it with 400 as a problem detail naming `status`.
- **AC-36** When the list of loan applications is read with the status Expired, the system shall return an empty
  list, as Expired applications are left out of lists (AC-31).
- **AC-37** The system shall list loan applications newest first, with or without a status. (Behaviour change:
  today the list is oldest first; changed on 22 Dec 2026 at the user's request, as no one reads this data oldest
  first.)

**Business dates** (Behaviour change: today every date is taken in UTC; added on 22 Dec 2026 for INC-37)

- **AC-38** The system shall take today's date, and the date of an event such as sending the contract, in the
  lender's time zone, Australia/Sydney. (Times it returns stay in UTC, as AC-32 says.)
- **AC-39** If the lender's time zone setting isn't a known time zone, then the system shall refuse to start, with
  an error naming the setting.

**Existing data**

- **AC-27** When the database is migrated, the system shall keep existing applications: Submitted stays Submitted,
  Approved becomes Credit approved, and Rejected becomes Declined with the reason code `MIGRATED`.

## Out of scope

- A time zone per customer, broker or branch: the lender works in one time zone (D-20).
- Checking that the caller has the action's role, that an applicant owns the application, and recording which user
  acted: LP-4.
- The conditions themselves: credit check (LP-23), affordability (LP-20), valuation (LP-6), manager approval above
  $250,000 (LP-4).
- Checklist items that people tick by hand, such as "ID sighted": a possible later backlog item.
- Storing the signed contract document itself: LP-2 keeps only its reference.
- Paging, filtering or sorting the status history: not needed while histories are short (design, Non-functional).
- Filtering the list of loan applications by more than one status at once, or by anything but status; paging it, or
  letting the caller choose another order than newest first (a sort parameter) (D-19).
- Limiting who may read the status history or its reason text: LP-4.
- Sending the contract, recording the signature and booking the loan automatically, and what those events do while
  an application is on hold: LP-8 and LP-19.
- Notifications and reports by reason code, including warning an applicant before their Draft expires.
- Deleting or anonymising the personal data in Expired applications: decided with consent and data deletion (LP-21)
  and LP-4's retention periods.
