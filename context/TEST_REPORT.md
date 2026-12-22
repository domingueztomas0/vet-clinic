# Test report

The existing suite is extensive: a full state machine matrix, transition, payment, line item, audit, security, search, pet history and end-to-end tests. The gaps below are the ones that remained. New tests are in `src/test/java/com/tomas/vetclinic/e2e/GapCoverageIntegrationTest.java`.

## Gaps

| # | Gap | Rule | Covered |
|---|---|---|---|
| 1 | Token of a deactivated employee is still accepted | Employee active flag, section 7 security | Yes, test disabled (bug) |
| 2 | Content of the rollback audit row (old status, new status plus reason, employee, timestamp) not asserted | BR 7, AC 8 | Yes |
| 3 | Rejected transitions (409) writing no audit row, checked through the audit endpoint | BR 2, AC 5, AC 8 | Yes |
| 4 | After a rollback to IN_PROGRESS, line items are editable again and payments are rejected | BR 5, payments only in READY | Yes |
| 5 | Fractional prices and payments: total 60.67, balance 0.01 blocks PAID, exact payment allows it | BR 3, BR 4, AC 6, AC 7 | Yes |
| 6 | Invalid filter values on the appointment list return 400 | Section 8 error format | Yes |
| 7 | A pet of a soft-deleted owner cannot be booked, while its past appointments stay readable | BR 8, AC 9 | Yes |
| 8 | Pet soft-delete has no open-appointment guard (BR 9 only names owners) | BR 9 | No, spec does not require it |
| 9 | Concurrency of rollbacks and check-in guard races | BR 1 | No, low value |

## Bugs found

### BUG-1: JWT of a deactivated employee keeps working

Test: `GapCoverageIntegrationTest.rejectsTheTokenOfAnEmployeeAfterTheyAreDeactivated` (marked `@Disabled("BUG: ...")`).

Steps to reproduce:
1. As ADMIN, create a VET and log in as that VET to get a token.
2. `GET /api/appointments` with the VET token returns 200.
3. As ADMIN, `DELETE /api/employees/{vetId}` returns 204 (employee is deactivated).
4. `GET /api/appointments` with the same VET token still returns 200. Expected 401.

Cause: `SecurityConfig` validates only the signature and expiry of the JWT. The active flag is checked only in `AuthService` at login.
