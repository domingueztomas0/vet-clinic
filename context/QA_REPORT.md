# QA Report: Vet Clinic API

Date: 2026-12-22. Build under test: branch `feature/agents-mcp`, commit `988de4e`.
Method: app started with `./mvnw spring-boot:run`, driven through Swagger UI (`/swagger-ui/index.html`) in a real browser (Playwright). Tokens obtained via `POST /api/auth/login` and applied with the **Authorize** button. Users: `admin/admin123` (seeded), `vet1` (id 2), `vet2` (id 3), both created by the ADMIN during the run.

Test data created: owners 1 (Alice, +1-555-0101) and 2 (Bob, +1-555-0202); pets 1 Rex (chip CHIP-900001), 2 Misty, 3 Bella, 4 Tweety, 5 Tweety2, 6 Luna (CHIP-900003); service CONSULT (50.00, later 80.00); medication AMOX-250 (sale 10.00); appointments 1 to 6.

Result: 61 scenarios run, 58 PASS, 3 FAIL. Two new bugs (QA-01, QA-02) and the known deactivated-token bug confirmed (KNOWN-1, scenario 8).

## Scenarios run

Status codes are the ones actually observed in Swagger UI. "Body" refers to the shared error JSON `{timestamp,status,error,message,path,details}` unless noted.

### Authentication

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 1 | Login wrong password | POST /api/auth/login `{admin, wrong}` | 401 JSON error | 401, message "Invalid username or password" | PASS |
| 2 | Login valid | POST /api/auth/login `{admin, admin123}` | 200 + token | 200, `{token, tokenType: Bearer, expiresAt, role: ADMIN}` | PASS |
| 3 | Authorize in Swagger | Paste token in Authorize, call GET list | Protected call succeeds | 200 | PASS |
| 4 | No token | Logout in Authorize, call GET /api/appointments, POST /api/owners, GET /api/audit-logs, POST transitions | 401 JSON | 401 "Authentication is required" on all four | PASS |
| 5 | Tampered token | Authorize with altered signature, GET /api/appointments | 401 | 401 | PASS |
| 6 | H2 console and actuator env | Browse `/h2-console`, `/actuator/env`, `/api/owners` without token | Not exposed | 401 on all | PASS |
| 7 | Inactive employee login | Deactivate vet2, POST login as vet2 | 401 | 401 | PASS |
| 8 | Deactivated employee's existing token | After step 7, call GET /api/appointments with vet2's token issued before deactivation | 401 | 200 with data | FAIL (KNOWN-1, already documented) |

### Owners

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 9 | Owner validation | POST /api/owners `{fullName:"", phone:"", email:"bad"}` | 400 with details per field | 400, details for phone (2), fullName, email | PASS |
| 10 | Create owner | POST `{Alice Johnson, +1-555-0101, alice@example.com}` | Created | 201, id 1 | PASS |
| 11 | Duplicate phone | POST second owner with +1-555-0101 | 409 clear message | 409 "Phone '+1-555-0101' is already registered to another owner" | PASS |
| 12 | Owner soft delete blocked by open appointment | DELETE /api/owners/1 while Misty's appointment is BOOKED | 409 | 409 "Owner 1 has pets with open appointments and cannot be deleted" | PASS |
| 13 | Owner soft delete allowed | Cancel appointment 2, DELETE /api/owners/1 (other appointments CLOSED/CANCELLED) | 204 | 204 | PASS |
| 14 | Deleted owner hidden | GET /api/owners/1; GET /api/owners list; GET /api/search by name, phone, pet name, chip of the deleted owner | 404; absent; empty | 404; only Bob listed; `{"pets":[],"owners":[]}` for all searches | PASS |

### Pets

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 15 | Pet validation | POST /api/owners/1/pets with blank name | 400 | 400, `name: must not be blank` | PASS |
| 16 | Pet invalid values | future dateOfBirth, weight -3 | 400 | 400, details for dateOfBirth and weight | PASS |
| 17 | Invalid species | `"species":"HAMSTER"` | 400 | 400 "Malformed JSON request body" | PASS |
| 18 | Create pets | Rex (chip), Misty (chip), Bella, Tweety, Luna | Created | 201 for all | PASS |
| 19 | Duplicate chip | POST Misty with Rex's chip | 409 | 409 "Chip number 'CHIP-900001' is already registered to another pet" | PASS |
| 20 | Unknown owner | POST /api/owners/999/pets | 404 | 404 "Owner 999 not found" | PASS |
| 21 | Several pets without chip | Two pets with `chipNumber:""` | Both accepted, chip stored as null | Both 201, `chipNumber:null` | PASS |
| 22 | Pet soft delete | DELETE /api/pets/3 | 204; pet absent from search | 204; Bella absent from search | PASS |

### Employees, services, medications

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 23 | Employee validation | POST /api/employees blank name, username "ab", password "short" | 400 with details | 400, details for username, password, fullName | PASS |
| 24 | Create VETs | vet1, vet2 | Created, no password in response | 201, no `password`/`passwordHash` in create or list responses | PASS |
| 25 | Duplicate username | POST username `vet1` | 409 | 409 "Username 'vet1' is already in use" | PASS |
| 26 | Specialization on ADMIN | POST role ADMIN with specialization | 400 | 400 "specialization is allowed only for VET employees" | PASS |
| 27 | Self deactivation | DELETE /api/employees/1 as admin | 409 | 409 "You cannot deactivate your own account" | PASS |
| 28 | Catalog validation and duplicates | POST service blank/0/-5; duplicate code; duplicate SKU | 400; 409; 409 | 400 with 4 details; 409; 409 | PASS |
| 29 | Delete referenced service | DELETE /api/services/1 after use in a line item | 409 | 409 "Service 1 is used by a line item and cannot be deleted" | PASS |

### Appointments: booking, lifecycle, line items, payments

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 30 | Book validation | POST /api/appointments `{petId:1}` | 400 | 400, complaint, vetId, dateTime | PASS |
| 31 | Book with non-VET and inactive vet | vetId 1 (ADMIN); vetId 3 after deactivation | 400 | 400 "Employee N is not an active vet" for both | PASS |
| 32 | Book | POST pet 1, vet 2 | 201, BOOKED, total 0, balance 0, responsibleAdminId 1 | As expected | PASS |
| 33 | Book for soft-deleted pet/owner | POST for pet 1 after owner 1 deleted | 409 | 409 "Pet 1 or its owner was deleted and cannot get appointments" | PASS |
| 34 | Full lifecycle with ON_HOLD (appointment 1) | ADMIN BOOKED to CHECKED_IN; vet1 to IN_PROGRESS; ON_HOLD with reason; back to IN_PROGRESS; READY; ADMIN payments; PAID; CLOSED | Each step 200 | All 200, status as expected | PASS |
| 35 | ON_HOLD without reason | vet1 IN_PROGRESS to ON_HOLD with no reason | 409 | 409 "A reason is required" | PASS |
| 36 | READY guard: empty diagnosis | PATCH diagnosis "   ", then to READY | 409 | 409 "A diagnosis is required"; after real diagnosis, 200 | PASS |
| 37 | Line items, total, balance | vet1 adds service x2 (50.00) and medication x3 (10.00) | total 130, balance 130 | total 130, balance 130, unitPrice copied, performer = vet1 | PASS |
| 38 | Line item validation | both ids; no ids; quantity 0; unknown service | 400; 400; 400; 404 | As expected ("exactly one of serviceId and medicationId is required", "must be greater than or equal to 1", "Service 999 not found") | PASS |
| 39 | Price copied | ADMIN PUT service price 80.00; GET appointment 1; add new item to appointment 6 | Old item stays 50, new item 80 | Appointment 1 still 50; appointment 6 new item unitPrice 80 | PASS |
| 40 | Remove line item and prescription | vet1 DELETE item 3 of appointment 6; item 1 via appointment 6; add and remove prescription | total back to 0; foreign item 404; prescription gone | total 0; 404 "Line item 1 not found in appointment 6"; prescription removed | PASS |
| 41 | Editing outside editable states | vet1 add line item, prescription, PATCH notes while READY | 409 each | 409 for all three, with state in message | PASS |
| 42 | Payments | 0 and -5; 100.00; 30.01; 30.00; another payment at balance 0; payment as VET | 400; balance 30; 409; balance 0; 409; 403 | As expected. Messages "The payment of 30.01 exceeds the balance of 30.00" | PASS |
| 43 | READY to PAID with non-zero balance | ADMIN READY to PAID with balance 130, vet1 tries PAID | 409 (both) | 409 "The balance must be exactly zero"; 409 "not allowed" for VET | PASS |
| 44 | Rollback PAID to READY keeps payments | ADMIN PAID to READY with reason; then PAID, CLOSED | 200, payments kept | 200, 2 payments kept, balance 0; PAID and CLOSED 200 | PASS |

### Appointments: invalid transitions, cancel, rollback, audit

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 45 | Invalid transitions | ADMIN on BOOKED: IN_PROGRESS, PAID, BOOKED (self); ADMIN CHECKED_IN to IN_PROGRESS; CLOSED to PAID with reason | 409, status unchanged | 409 for all ("Transition from X to Y is not allowed" or "current user is not allowed ...") | PASS |
| 46 | Cancel | Without reason; reason "   "; with reason (from BOOKED, appointment 4; from CHECKED_IN, appointment 5) | 409; 409; 200 + reason stored | 409 "A reason is required"; 409; 200, `cancellationReason` stored | PASS |
| 47 | Terminal states | CANCELLED to BOOKED and to CHECKED_IN with reason | 409 | 409 for both | PASS |
| 48 | Rollback rules | ADMIN CHECKED_IN to BOOKED without reason, then with reason; VET IN_PROGRESS to CHECKED_IN with reason; ADMIN ON_HOLD to IN_PROGRESS without and with reason | 409; 200; 409; 409; 200 | As expected | PASS |
| 49 | Check-in with soft-deleted pet | Soft delete pet 3, ADMIN BOOKED to CHECKED_IN on its appointment | 409 | 409 "The pet is deleted" | PASS |
| 50 | Unknown appointment | GET /api/appointments/999 | 404 | 404 "Appointment 999 not found" | PASS |
| 51 | Audit consistency | GET /api/audit-logs entityType=APPOINTMENT entityId=1 after the full flow | 13 rows: 9 status changes (one is STATUS_ROLLBACK), 2 LINE_ITEM_ADDED, 2 PAYMENT_REGISTERED; none for rejected attempts | Exactly 13 rows, each with employeeId, username, timestamp, old/new values (e.g. `total=130.00; balance=30.00` to `balance=0.00`); rollback row has `reason=` | PASS |

### Search, history, listings

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 52 | Search | Empty query; `q=alice`; `q=BOB`; `q=CHIP-900003`; `q=0202` | 400; matches; case-insensitive; chip exact; partial phone | 400 "At least one of q, ownerName, phone, petName or chip is required"; matches as expected; soft-deleted pet absent | PASS |
| 53 | Pet history after soft delete | ADMIN GET /api/pets/1/history (pet of deleted owner) | Returns appointments 4 and 1 with line items, diagnosis, prescriptions | 200, both appointments with full data, newest first | PASS |
| 54 | Appointment list includes deleted pet/owner | ADMIN GET /api/appointments | All 5 (then 6) appointments including those of deleted pet/owner | All returned with pet summary | PASS |

### Authorization by role

| # | Scenario | Steps | Expected | Actual | Result |
|---|---|---|---|---|---|
| 55 | VET on ADMIN-only endpoints (valid bodies) | vet2: POST /api/owners, POST /api/appointments, POST /api/employees, GET /api/audit-logs; POST payments | 403 | 403 on all | PASS |
| 56 | VET on ADMIN-only endpoint with invalid body | vet2: POST /api/owners `{"fullName":"","phone":""}`; POST /api/employees with ADMIN+specialization | 403 | 400 validation error | FAIL (QA-02) |
| 57 | VET isolation, read | vet2 GET /api/appointments/1; GET payments of appointment 2 as vet1 | 403 | 403 | PASS |
| 58 | VET isolation, write | vet2 POST transitions on appointment 1; vet1 POST line item on appointment 2 | 403 | 403 | PASS |
| 59 | VET isolation, lists | vet2 list; vet2 list with vetId=2; vet1 history of pet 2 | Only own; empty; empty | Only appointment 2; empty page; empty page | PASS |
| 60 | ADMIN on VET-only endpoints | ADMIN POST line item and PATCH clinical notes on appointment 6 | 403 | 403 for both | PASS |
| 61 | Paginated list with Swagger default pageable | "Try it out" with the default `pageable` `{page:0,size:1,sort:["string"]}` on GET /api/appointments and GET /api/owners | 200 or 400 | 500 | FAIL (QA-01) |

Totals: 61 numbered scenarios, 3 FAIL rows (8, 56, 61). Row 8 is the known bug, rows 56 and 61 are the new bugs.

## Bugs

### QA-01 (Medium): unknown or invalid `sort` on paginated lists returns 500 instead of 400

- Affects: every paginated list built on `Pageable` (confirmed on GET /api/appointments and GET /api/owners).
- User: any (ADMIN used).
- Reproduction: open Swagger UI, expand GET /api/appointments (or /api/owners), click "Try it out", leave the pre-filled `pageable` value `{"page":0,"size":1,"sort":["string"]}` untouched, click Execute.
- Expected: 400 with the standard error body (the client sent a sort property that does not exist), or the default list.
- Actual: 500
  `{"timestamp":"2026-12-22T13:58:41.921105600Z","status":500,"error":"Internal Server Error","message":"Unexpected error","path":"/api/appointments","details":[]}`
- Evidence: server log (`target/qa-run.log`) shows `InvalidDataAccessApiUsageException: Sort expression '["string"]: ASC' must only contain property references or aliases used in the select clause` thrown from the repository query. The same call with `{"page":0,"size":20}` returns 200.
- Impact: the very first "Try it out" a tester or API consumer runs on any list endpoint fails with a 500; TASK.md section 8 expects 400 for bad input and PLAN Assumption 4 reserves 500 for unexpected errors.

### QA-02 (Low): validation runs before authorization on ADMIN-only write endpoints

- Affects: POST /api/owners and POST /api/employees (same pattern is likely on the other ADMIN-only POST/PUT endpoints with `@Valid` bodies; not checked individually).
- User: VET (`vet2`).
- Reproduction: authorize as a VET. POST /api/owners with `{"fullName":"","phone":""}`.
- Expected: 403 (`Access is denied`), as a VET is never allowed to call this endpoint (acceptance criterion 3).
- Actual: 400 `Validation failed` with details for `phone` and `fullName`. The same endpoint with a valid body returns 403. POST /api/employees with an invalid body (`role:"ADMIN"` plus `specialization`) as a VET also returned 400 `specialization is allowed only for VET employees`, a valid body returned 403.
- Evidence: responses recorded in scenario 56 and 55.
- Impact: a VET can probe validation rules of admin endpoints; the status code is inconsistent for the same role and endpoint. Likely cause: `@PreAuthorize` method security is evaluated after request-body binding and validation.

### KNOWN-1 (Known, not new): JWT of a deactivated employee keeps working

- Documented in `context/TEST_REPORT.md` as BUG-1. Reproduced here.
- Reproduction: login as vet2 (token issued), as ADMIN `DELETE /api/employees/3` returns 204, login as vet2 returns 401, but `GET /api/appointments` with the old vet2 token returns 200 with vet2's appointments.
- Expected: 401. Actual: 200.

## Observations

1. Swagger documents create endpoints (POST owners, pets, etc.) with response `200`, while the real status is `201`. The documented responses table lists only 200 and the error responses are shown as "Undocumented" (401, 403, 404, 409, 400 are not in the OpenAPI spec).
2. The Swagger example `pageable` object defaults to `size:1` and a bogus `sort`, which makes manual testing awkward (see QA-01). Documenting `page`, `size` and `sort` as plain query parameters would help.
3. Whitespace-only clinical notes are accepted and stored (diagnosis `"   "` saved as blank). The READY guard correctly treats it as empty, so no business rule is broken.
4. A payment attempt on a fully paid READY appointment gives "The payment of 30.00 exceeds the balance of 0.00". It is correct, but a dedicated message such as "balance is already zero" would be clearer.
5. Business rule violations and permission problems share the 409 status: a role that may not perform a transition (for example ADMIN CHECKED_IN to IN_PROGRESS, VET rollback) returns 409 "The current user is not allowed to move...", not 403. This follows the plan ("409 or 403 as designed") and acceptance criterion 5, but API clients cannot distinguish "wrong role" from "wrong state" by status code.
6. List and history endpoints still show appointments of a deactivated VET, as designed (Assumption 7).
7. Rejected transitions leave no audit rows (verified: appointment 1 has exactly 13 rows for the 13 accepted changes).
8. Error messages never contain stack traces (the 500 in QA-01 returns the generic "Unexpected error").

## Not tested

- Path parameter of non-numeric type (`/api/appointments/abc`): Swagger UI blocks the request client-side, so the server response was not observed.
- Concurrent payments / optimistic-lock 409: needs parallel requests, not practical through Swagger UI.
- Expired token: tokens last 1 hour and could not be expired within the session.
- Date range (`from`, `to`) and `status`/`petId` filters on GET /api/appointments, and audit log filters `action`, `employeeId`, `from`, `to`: not exercised (covered by the existing automated tests; only `entityType`+`entityId` was checked here).
- PUT /api/owners, /api/pets, /api/employees, /api/medications (update flows), duplicate phone or chip on update: not exercised, except PUT /api/services (price change).
- Owner and pet validation of the phone pattern with unusual formats beyond the blank/invalid cases above.
- ADMIN rollbacks IN_PROGRESS to CHECKED_IN, READY to IN_PROGRESS: only CHECKED_IN to BOOKED, ON_HOLD to IN_PROGRESS and PAID to READY were exercised.
- VET isolation for PATCH clinical-notes on another vet's appointment, DELETE line item/prescription of another vet's appointment: the same authorization check returned 403 for the other write endpoints tested.

## Fixes

Date: 2026-12-23. Each regression test was run before the fix and failed with the symptom from the report (500, 400, 200 where 400, 403 and 401 were expected), then passed after the fix. `./mvnw verify`: 482 tests, 0 failures, 0 skipped.

### QA-01: unknown or invalid `sort` returned 500

- Cause: the sort property reaches the query unchecked. Derived queries (for example `findByDeletedFalse`) throw `PropertyReferenceException`; `@Query` queries throw `InvalidDataAccessApiUsageException` wrapping a Hibernate `SemanticException` ("Could not resolve attribute ...") or Spring Data's "Sort expression ... must only contain property references" error (the case when Swagger sends `["string"]`). None had a handler, so they fell through to the generic 500.
- Fix: `GlobalExceptionHandler` maps `PropertyReferenceException`, and an `InvalidDataAccessApiUsageException` whose cause chain contains a sort error, to 400 in the shared format with a `sort` detail (`Invalid sort property 'x'`). Any other `InvalidDataAccessApiUsageException` still returns the generic 500. The message never includes entity names or query text.
- Note: `GET /api/pets/{petId}/history` has a fixed newest-first order and ignores the client sort by design (`PetHistoryService`), so it answers 200 and never failed.
- Regression tests (`SortValidationIntegrationTest`):
  - `returns400InTheSharedErrorFormatForAnUnknownSortPropertyOnEveryPaginatedEndpoint`
  - `returns400ForAnUnknownSortPropertyWithADirectionAndForAnyOneOfSeveralSortParameters`
  - guards: `stillSortsByAValidPropertyAndKeepsTheDefaultOrderWhenNoSortIsGiven`, `petHistoryHasAFixedOrderAndIgnoresTheSortInsteadOfFailing`

### QA-02: validation ran before authorization on ADMIN-only writes

- Cause: `@PreAuthorize` is method security, evaluated when the controller method is invoked, which is after Spring MVC has bound and validated the `@Valid @RequestBody`. A VET with an invalid or malformed body therefore got 400 instead of 403. This affected every ADMIN-only endpoint that takes a body, not only the two found in QA.
- Fix: `SecurityConfig` now also enforces the ADMIN role in the filter chain, which runs before the controller: `/api/employees/**`; POST on owners, owner pets, services, medications, appointments and payments; PUT and DELETE on owners, pets, services and medications. `@PreAuthorize` stays as a second layer. A request without a token still gets 401.
- Regression tests (`AuthorizationBeforeValidationIntegrationTest`):
  - `returns403ForAVetSendingAnInvalidBodyToAnAdminOnlyWriteEndpoint` (12 endpoints)
  - `returns403ForAVetSendingAMalformedBodyToAnAdminOnlyWriteEndpoint`
  - `returns403ForAVetSendingTheQaReproductionBodiesToOwnersAndEmployees`
  - guards: `stillReturns400ForAnAdminSendingAnInvalidBody`, `returns401ForARequestWithoutATokenBeforeValidatingTheBody`

### KNOWN-1: JWT of a deactivated employee kept working

- Cause: the JWT decoder only checked signature and expiry. The `active` flag was read at login only, so a token issued before deactivation stayed valid until it expired (up to 1 hour).
- Fix: new `ActiveEmployeeJwtValidator` is added to the decoder's validators in `SecurityConfig`. On every request it loads the employee from the `employeeId` claim and rejects the token (401, shared error format) if the employee is missing or inactive, or the claim is absent. Cost: one primary-key lookup per authenticated request.
- Regression test: `GapCoverageIntegrationTest.rejectsTheTokenOfAnEmployeeAfterTheyAreDeactivated` (the `@Disabled` was removed).

## Re-test

Date: 2026-12-23. Scope: only QA-01, QA-02 and KNOWN-1, after the fixes above. Method: fresh app (`./mvnw spring-boot:run`, empty H2, seeded `admin/admin123`), driven through Swagger UI in a real browser (Playwright). VET employees vet1 (id 2) and vet2 (id 3) were created by the ADMIN for the run. Result: 3 of 3 PASS.

| Item | Result |
|---|---|
| QA-01 | PASS |
| QA-02 | PASS |
| KNOWN-1 | PASS |

### QA-01: PASS

- GET /api/appointments with the untouched default pageable `{"page":0,"size":1,"sort":["string"]}`: 400 (was 500). Body: `{status:400, error:"Bad Request", message:"Invalid sort property in '[\"string\"]'", path:"/api/appointments", details:[{field:"sort", message:"Invalid sort property in '[\"string\"]'"}]}`.
- GET /api/owners with the same default: the same 400, `path:"/api/owners"`.
- `{"page":0,"size":20}` on both endpoints: 200 with an empty page.
- A valid sort (`"sort":"dateTime,desc"` on appointments, `"sort":"fullName,asc"` on owners): 200. Both lists were empty, so the ordering itself was not checked in the browser.
- Note: Swagger UI sends the `sort` array as the literal string `["string"]`. A valid sort has to be typed as a plain string.

### QA-02: PASS

- VET (vet2), POST /api/owners `{"fullName":"","phone":""}`: 403 `Access is denied` (was 400).
- VET, POST /api/employees with role ADMIN plus a specialization: 403, same shape (was 400).
- VET, valid owner body and valid employee body: 403 each.
- ADMIN, invalid owner body: 400 "Validation failed" with details for `fullName` and `phone`. ADMIN, ADMIN+specialization employee body: 400 with field `specializationAllowedForRole`. Validation still works for the allowed role.
- No token, invalid owner and employee bodies: 401 "Authentication is required". A valid body with no token was not tried.

### KNOWN-1: PASS

- vet1 token before deactivation, GET /api/appointments: 200.
- ADMIN DELETE /api/employees/2: 204.
- Login as vet1: 401 "Invalid username or password".
- GET /api/appointments with the old vet1 token: 401 "Authentication is required" (was 200).
- ADMIN token on the same call: 200.

### Notes

- No unexpected behavior was seen. The 400, 401 and 403 responses show up as console errors in the browser, which is expected.
