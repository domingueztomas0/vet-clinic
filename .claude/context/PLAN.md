# Implementation Plan: Veterinary Clinic Management API

## Summary

The project is a bare Spring Boot 4.2.0 / Java 21 skeleton (base package `com.tomas.vetclinic`). It already has Web MVC, Data JPA, Validation, Actuator, H2 and the matching test starters. It has no security or JWT dependency yet, and `application.properties` only sets the application name. The plan builds foundations first: error handling, then security and JWT with employees. Next come the CRUD entities (owners, pets, price list) and search, then the audit infrastructure. The appointment core follows: a pure, separately tested state machine, then transitions, line items and prescriptions, and payments. The last increments cover the cross-cutting rules (soft-delete guards, pet history) and an end-to-end hardening pass. Every increment keeps `./mvnw verify` green.

## Assumptions

Each point below is a decision where TASK.md is ambiguous. Please review them.

1. Package layout is feature-based under `com.tomas.vetclinic`: `common` (errors, base classes), `security`, `employee`, `owner`, `pet`, `catalog` (service and medication), `appointment`, `audit`, `search`. DTOs are Java records, and entities are never exposed directly.
2. JWT is HMAC-signed (HS256). The secret and expiry are configured in `application.properties` (`app.jwt.secret`, `app.jwt.expiration-minutes`) with a dev default, and tests override the secret. The library is whichever Spring Security JWT support resolves cleanly with Boot 4.2 (for example the oauth2 resource server starter with Nimbus). Plain `jjwt` is the fallback. The implementer picks one and records the choice in the INC-02 commit.
3. Passwords are hashed with BCrypt. A default ADMIN is seeded at startup only when no employee exists, with credentials from properties (dev default `admin` / `admin123`). This is needed so the system can be bootstrapped, and it is not a new feature. Test profiles seed their own users.
4. Error JSON format for all errors: `{ "timestamp", "status", "error", "message", "path", "details": [ {"field","message"} ] }`. Mapping: 400 validation or malformed input, 401 unauthenticated, 403 forbidden, 404 not found, 409 business rule violation, invalid transition, or unique constraint conflict.
5. Money is `BigDecimal` with precision 12, scale 2. Appointment date and time is a `LocalDateTime`. Audit timestamps are `Instant`. The schema uses only portable types (no H2-specific SQL). `spring.jpa.hibernate.ddl-auto=create-drop` is used for H2 dev and tests, with no migration tool.
6. Lists are paginated (Spring `Pageable`, default size 20). Controllers keep returning Spring Data `Page<Dto>`, serialized once for all lists with `PageSerializationMode.VIA_DTO` (enabled in INC-04), giving the stable JSON shape `{ "content": [...], "page": { "size", "number", "totalElements", "totalPages" } }`. Filters are optional query parameters.
7. DELETE semantics:
   - Owner and pet: soft delete.
   - Employee: deactivate (`active=false`). Inactive employees cannot log in, and their historical appointments are kept.
   - Service and medication: hard delete, answered with 409 if they are referenced by a line item or prescription.
8. Authorization matrix:
   - Reads of owners, pets, services, medications and search are open to ADMIN and VET.
   - Writes of owners, pets, employees, services and medications, and the audit log read, are ADMIN only.
   - Appointment creation is ADMIN only, and the creator becomes the responsible admin.
   - Line items, prescriptions and clinical-note edits (anamnesis, diagnosis, examination notes) are done by the assigned VET only.
   - Payments are registered by ADMIN only.
9. A VET who requests a single appointment assigned to another vet gets 403. List and history endpoints silently restrict a VET to their own appointments (a vet-filter parameter naming another vet returns an empty result). Pet history follows the same rule, so a VET sees only their own appointments of a pet. ADMIN sees all.
10. Rollback means moving one step back along the reverse of an edge in the state diagram, ADMIN only, with a reason and an audit entry:
    - CHECKED_IN to BOOKED
    - IN_PROGRESS to CHECKED_IN
    - ON_HOLD to IN_PROGRESS
    - READY to IN_PROGRESS
    - PAID to READY
    - CLOSED to PAID is not allowed because CLOSED is terminal.
    - Rolling back out of CANCELLED is not allowed.
    - ON_HOLD to IN_PROGRESS by an ADMIN is treated as a rollback (reason required). By the assigned VET it is the normal forward edge.
    - Payments and line items are not deleted by a rollback.
11. Payments are accepted only while the appointment is `READY`, because the flow is "discharge and pay". Payments are never deleted or edited. Registering a payment writes one audit entry (rule 7).
12. READY to PAID with a total of 0 (no line items) is allowed, since the balance is exactly zero.
13. Audit entries: one per status change, one per line-item add, one per line-item remove, and one per payment. Prescription changes and clinical-note edits do not change the total, so they write no audit entry. Old and new values are stored as short JSON or text strings (status, or total and balance).
14. Line-item requests carry `serviceId` or `medicationId` (exactly one of them), `quantity` (at least 1) and optional `performerId`. `performerId` defaults to the acting VET and must be an active employee.
15. One transition endpoint receives the target status: `POST /api/appointments/{id}/transitions` with body `{ "targetStatus", "reason" }`. The state machine decides whether it is a forward move, a cancellation or a rollback.
16. Soft-deleted pets and owners cannot get new appointments (409). They still appear inside existing appointments and in pet history.
17. Search is a case-insensitive "contains" match on owner full name, owner phone and pet name, and an exact match on chip number. It returns only active owners and pets.
18. Appointment scheduling in the past, double-booking and availability checks are not enforced (out of scope).
19. Integration tests use `@SpringBootTest` with MockMvc and a test-only helper that issues JWTs for seeded ADMIN and VET users. The Boot 4 modular test starters already in `pom.xml` are used, and `spring-boot-starter-security-test` is added in INC-02.
20. Search (INC-07) is the one exception to Assumption 6: it is not paginated. Each of its two result lists (`pets`, `owners`) is capped at 50 entries (`SearchService.MAX_RESULTS`), ordered by name then id, with no truncation flag. Clients narrow the query to see more. This is a deliberate decision, not a gap, and no later increment changes it. In the search response, `owners[].pets` is the owner's full list of active pets (not only the pets that matched), unlike the top-level `pets` list, which holds only matching pets.

---

### INC-01: Foundations - error handling, configuration, health
- Status: completed
- Goal: Provide the consistent JSON error contract and base configuration that every later increment relies on, and expose `/actuator/health`.
- Depends on: none
- Scope:
  - `application.properties`: H2 in-memory datasource, `ddl-auto=create-drop`, `open-in-view=false`, actuator exposure limited to `health`, `spring.jackson` ISO date config.
  - `common` package: `ErrorResponse` record (format in Assumption 4), `ApiException` hierarchy (`NotFoundException` 404, `ConflictException` 409, `BusinessRuleException` as a 409 subtype or equivalent), and `GlobalExceptionHandler` (`@RestControllerAdvice`).
  - The handler maps `MethodArgumentNotValidException`, `ConstraintViolationException`, `HttpMessageNotReadableException` and type mismatch to 400 with `details`. It maps `DataIntegrityViolationException` to 409. A catch-all returns 500 without a stack trace.
  - `BaseEntity` (id generated, `createdAt`) as a `@MappedSuperclass`, with JPA auditing only if needed.
  - A throwaway test-only controller (in `src/test`) that triggers each error type.
- Completion criteria:
  - `GET /actuator/health` returns 200 with `{"status":"UP"}` (MockMvc test).
  - Tests prove that an invalid body gives 400 with a populated `details` field and message, a thrown `NotFoundException` gives 404, a `ConflictException` gives 409, and a malformed JSON body gives 400. All use the Assumption 4 JSON shape.
  - `./mvnw verify` passes.
- Covers: 8 (error format), Acceptance 1, 2

### INC-02: Security, JWT authentication and Employee entity
- Status: completed
- Goal: Make the API stateless-secured, with a login endpoint issuing JWTs and role-based authorization, so all later endpoints are protected from the start.
- Depends on: INC-01
- Scope:
  - Add dependencies: `spring-boot-starter-security`, the JWT support chosen under Assumption 2, and `spring-boot-starter-security-test` (test scope).
  - `Employee` entity: fullName, role enum (`ADMIN`, `VET`), specialization (nullable), unique username, passwordHash, active flag. `EmployeeRepository`.
  - `POST /api/auth/login` (`{username, password}`) returns `{token, tokenType, expiresAt, role}`. Wrong credentials or an inactive employee return 401 in the standard error format.
  - `SecurityConfig`: stateless sessions, CSRF off, `/api/auth/login` and `/actuator/health` public, everything else authenticated, and a JWT filter or resource server reading the role claim as `ROLE_ADMIN` or `ROLE_VET`. Method security enabled (`@EnableMethodSecurity`).
  - JSON `AuthenticationEntryPoint` (401) and `AccessDeniedHandler` (403) using `ErrorResponse`.
  - `CurrentUser` helper exposing employee id, username and role from the security context.
  - Bootstrap seeding of the default ADMIN (Assumption 3).
  - Test support: a `TestUsers` or JWT helper that creates ADMIN and VET employees and returns bearer tokens.
  - A test-only endpoint pair (`@PreAuthorize("hasRole('ADMIN')")` and an authenticated-only one) to verify the rules.
- Completion criteria:
  - Login with valid credentials returns 200 and a token. Wrong password returns 401. An inactive employee returns 401.
  - A request with no token to a protected path returns 401 with the JSON error body.
  - A VET token on the ADMIN-only test endpoint returns 403 with the JSON error body. An ADMIN token gets 200.
  - An expired or tampered token returns 401.
  - `/actuator/health` is still reachable without a token.
  - The stored password hash is not the plain password (BCrypt).
  - `./mvnw verify` passes.
- Covers: 2 (roles), 7 (authentication endpoint), 8 (Spring Security JWT), Acceptance 2, 3

### INC-03: Employee CRUD
- Status: completed
- Goal: Let ADMIN manage clinic staff accounts.
- Depends on: INC-02
- Scope:
  - `/api/employees`: `POST`, `GET /{id}`, `GET` (paginated; optional filters `role` and `active`), `PUT /{id}`, `DELETE /{id}` (deactivate, Assumption 7). All ADMIN only.
  - DTOs with Bean Validation: fullName not blank, username not blank and 3 to 50 characters, a password of at least 8 characters on create (optional on update, re-hashed if given), role required, specialization allowed only for VET (optional).
  - A duplicate username is checked explicitly in the service (`existsByUsername`, excluding the employee itself on update) and returns 409 with the message "Username already exists" or equivalent. The generic `DataIntegrityViolationException` 409 is only the race-condition fallback (INC-01 review: it gives no clear message).
  - Response DTOs are records built from an explicit field list (id, fullName, username, role, specialization, active, createdAt). `Employee.passwordHash` has a public getter, so the entity is never serialized and the DTO never copies it. Use the existing `PasswordEncoder` bean for hashing.
  - An ADMIN cannot deactivate themself (409), using `CurrentUser.id()`.
  - Tests share one Spring context and database with the seeded `admin` and `TestUsers` rows, so list and filter tests create uniquely named data and never assume an empty table.
- Completion criteria:
  - An ADMIN creates a VET and the new VET can log in via `/api/auth/login`.
  - A blank fullName returns 400 with a `details` entry for that field. A duplicate username returns 409 and the body `message` mentions the username.
  - A VET token on any `/api/employees` endpoint returns 403, and no token returns 401.
  - After DELETE, the employee has `active=false` and login returns 401, while GET still returns the record.
  - The response JSON contains no `passwordHash` or `password` field.
  - `./mvnw verify` passes.
- Covers: 7 (CRUD for employees), Acceptance 3, 4

### INC-04: Owner CRUD with soft delete
- Status: completed
- Goal: Manage clients (pet owners) with unique phone, validation and soft deletion.
- Depends on: INC-02, INC-03
- Scope:
  - Page serialization, decided once for every list endpoint (INC-03 left a raw `Page` that logs a Spring Data WARN). Add a config class in `common` (for example `WebConfig`) annotated `@EnableSpringDataWebSupport(pageSerializationMode = PageSerializationMode.VIA_DTO)`. Controllers keep returning `Page<Dto>`, with no custom `PageResponse` type. Adapt the committed `GET /api/employees` tests in `EmployeeControllerTest` to the new JSON shape (`content` and `page.totalElements`, per Assumption 6). Later list increments follow this shape and need no extra work.
  - Convention for soft delete, same as INC-03 employee DELETE: `DELETE /api/owners/{id}` returns 200 with the deactivated (deleted) owner body, not 204.
  - `Owner` entity: fullName, unique phone, email, `deleted` flag (and optional `deletedAt`). A DB index on phone (the unique constraint plus an explicit `@Index`).
  - `/api/owners`: `POST` (ADMIN), `GET /{id}` (ADMIN and VET), `GET` list paginated (ADMIN and VET, active only), `PUT /{id}` (ADMIN), `DELETE /{id}` (ADMIN, soft delete).
  - Validation: fullName not blank, phone not blank and matching a simple phone pattern, email valid format (optional, per Assumption: nullable).
  - A duplicate phone is checked explicitly in the service (a repository `existsByPhone` that also counts soft-deleted owners, excluding the owner itself on update) and returns 409 with a message naming the phone (INC-01 review: the `DataIntegrityViolationException` 409 is generic, so it is only the race fallback). GET of a soft-deleted owner by id returns 404. The rule-9 guard is added in INC-14, and a hook (`OwnerService.softDelete`) is prepared for it.
- Completion criteria:
  - `GET /api/employees` and `GET /api/owners` return JSON with `content` and `page.totalElements`, `page.totalPages`, `page.size` and `page.number` (asserted in tests), and the Spring Data "PageImpl ... no stable JSON" WARN is no longer logged (the shape test proves `VIA_DTO` is active).
  - Creating an owner with a blank name returns 400. Creating one with an existing phone returns 409 with a clear message.
  - `DELETE /api/owners/{id}` returns 200 with the owner body, and a deleted owner is absent from `GET /api/owners` and `GET /api/owners/{id}` returns 404.
  - A VET can GET but gets 403 on POST, PUT and DELETE.
  - The unique and index constraints on phone exist (verified by a repository test that saves two owners with the same phone and expects `DataIntegrityViolationException`).
  - `./mvnw verify` passes.
- Covers: 3 (Owner), 5.8, 7 (owners CRUD), 8 (indexes on owner phone), Acceptance 3, 4

### INC-05: Pet CRUD with soft delete
- Status: completed
- Goal: Manage pets belonging to owners, with unique optional chip number and soft deletion.
- Depends on: INC-04
- Scope:
  - `Pet` entity: name, species enum (`DOG`, `CAT`, `OTHER`), breed, sex enum (`MALE`, `FEMALE`, `UNKNOWN`; recorded in Assumptions below), dateOfBirth (past or present), weight (positive), color, chipNumber (unique, nullable), `@ManyToOne` owner, `deleted` flag. Indexes on `name` and `chipNumber`.
  - Endpoints: `POST /api/owners/{ownerId}/pets` (ADMIN), `GET /api/pets/{id}` (ADMIN and VET), `GET /api/pets` (paginated, active only, optional `ownerId` filter), `GET /api/owners/{ownerId}/pets`, `PUT /api/pets/{id}` (ADMIN), `DELETE /api/pets/{id}` (ADMIN, soft delete, answered with 200 and the pet body like INC-03 and INC-04, not 204).
  - Creating a pet for a soft-deleted or non-existent owner returns 404. A duplicate chip number is checked explicitly in the service (`existsByChipNumber`, only when a chip is given, also counting soft-deleted pets, excluding the pet itself on update) and returns 409 with a message naming the chip number (the generic `DataIntegrityViolationException` 409 is only the race fallback). A blank name returns 400.
  - Soft-deleting an owner also hides that owner's pets from listings (pets of a deleted owner are filtered out via the owner's `deleted` flag). The pets themselves are not flagged.
  - Extra assumption recorded here: the sex values are `MALE`, `FEMALE`, `UNKNOWN`, because TASK.md does not enumerate them.
- Completion criteria:
  - Creating a pet with a blank name returns 400, and one with a duplicate chip number returns 409. Two pets with a null chip number are both accepted.
  - `DELETE /api/pets/{id}` returns 200 with the pet body. A deleted pet is not in `GET /api/pets` and `GET /api/pets/{id}` returns 404.
  - The pets of a soft-deleted owner are not returned by the listing.
  - A VET gets 403 on POST, PUT and DELETE.
  - A repository test confirms the indexes exist (via JPA metadata or the `INFORMATION_SCHEMA`) for `pet.name` and `pet.chip_number`.
  - `./mvnw verify` passes.
- Covers: 3 (Pet), 5.8, 6.1, 7 (pets CRUD), 8 (indexes on pet chip number and pet name), Acceptance 4

### INC-06: Service and Medication price lists CRUD
- Status: completed
- Goal: Provide the price-list catalog that line items and prescriptions will reference.
- Depends on: INC-02
- Scope:
  - `ServiceItem` entity (name the class to avoid clashing with Spring `@Service`; table `services`): unique code, name, durationMinutes (at least 1), price (at least 0).
  - `Medication` entity: unique SKU, name, dosageForm, purchasePrice and salePrice (at least 0).
  - `/api/services` and `/api/medications`: full CRUD. Reads for ADMIN and VET, writes for ADMIN only. Paginated list with an optional `name` contains filter. A duplicate code or SKU is checked explicitly in the service (excluding the item itself on update) and returns 409 with a message naming the code or SKU (the generic `DataIntegrityViolationException` 409 is only the race fallback). Delete of a referenced item returns 409 (Assumption 7; the reference check is wired fully in INC-12, and until then the DB FK handles it).
  - Price changes via PUT must not affect existing appointments (guaranteed in INC-12 by copying prices).
- Completion criteria:
  - An ADMIN can create, read, update, list and delete both catalogs.
  - A duplicate code or SKU returns 409. A negative price or blank name returns 400.
  - A VET can read but gets 403 on writes.
  - `./mvnw verify` passes.
- Covers: 3 (Service, Medication), 7 (services and medications CRUD), Acceptance 3, 4

### INC-07: Search endpoint
- Status: completed
- Goal: Let staff find active owners and pets by owner name, phone, pet name or chip number.
- Depends on: INC-05
- Scope:
  - `GET /api/search?q=...` (ADMIN and VET), plus the optional narrowing parameters `ownerName`, `phone`, `petName`, `chip`. The implementer picks one consistent design. At minimum, each of the four fields is searchable individually and `q` searches all four.
  - Matching per Assumption 17. The response is grouped: a list of matching pets (with their owner summary) and a list of matching owners (with a pet summary). Soft-deleted owners and pets are excluded, and so are pets of soft-deleted owners.
  - Repository queries use the existing indexes where possible (JPQL, no native SQL).
  - Blank `q` with no other parameter returns 400.
- Completion criteria:
  - Search by an exact phone returns that owner and their pets.
  - Search by an exact chip number returns that pet.
  - Search by a partial, case-insensitive owner name and pet name returns the matches.
  - A soft-deleted owner and a soft-deleted pet never appear in any search.
  - No token returns 401, and no query returns 400.
  - `./mvnw verify` passes.
- Covers: 6.6, 7 (search endpoint), Acceptance 9 (search part), 11

### INC-08: Audit log infrastructure and read endpoint
- Status: completed
- Goal: Provide the reusable audit service that later increments call, and the ADMIN-only endpoint to read it.
- Depends on: INC-02
- Scope:
  - `AuditLog` entity: entityType, entityId, action (enum or string such as `STATUS_CHANGE`, `STATUS_ROLLBACK`, `LINE_ITEM_ADDED`, `LINE_ITEM_REMOVED`, `PAYMENT_REGISTERED`), oldValue, newValue, employee (the acting employee id and username), timestamp (`Instant`). It is append-only, with no update or delete. An index on (entityType, entityId).
  - `AuditService.record(entityType, entityId, action, oldValue, newValue)` takes the actor from the existing `security.CurrentUser` bean (it reads the JWT principal, so service-level tests must set a JWT-based `Authentication`) and the timestamp from an injectable `Clock`. No `Clock` bean exists yet: this increment adds one in `common` (`Clock.systemUTC()`), and INC-13 reuses it. Test support: add a helper to `TestUsers` (or a sibling in `src/test/.../security`) that runs a block with the security context set to a given employee, with a `Jwt` principal carrying the same claims as `JwtService` tokens. It joins the caller's transaction (`Propagation.MANDATORY` or `REQUIRED`) so that an audit entry and the change it describes commit or roll back together.
  - `GET /api/audit-logs` (ADMIN only), paginated, newest first, filters `entityType`, `entityId`, `action`, `employeeId`, `from` and `to`.
- Completion criteria:
  - A test calling `AuditService.record` inside a transaction as a given user persists one row with the correct employee and a non-null timestamp.
  - If the surrounding transaction rolls back, no audit row remains.
  - An ADMIN can query `GET /api/audit-logs?entityType=APPOINTMENT&entityId=1` and sees only matching rows. A VET gets 403 and no token gets 401.
  - `./mvnw verify` passes.
- Covers: 3 (AuditLog), 5.7 (infrastructure), 7 (audit log endpoint), Acceptance 3, 8 (infrastructure)

### INC-09: Appointment entity - create, read, list
- Status: completed
- Goal: Introduce the core Appointment aggregate with booking, retrieval and filtered listing, including per-vet access control.
- Depends on: INC-03, INC-05, INC-08
- Scope:
  - `Appointment` entity: dateTime, pet (ManyToOne, includes soft-deleted pets for history), vet (Employee with role VET), responsibleAdmin (Employee), complaint, anamnesis, diagnosis, examinationNotes, status enum (`BOOKED`, `CHECKED_IN`, `IN_PROGRESS`, `ON_HOLD`, `READY`, `PAID`, `CLOSED`, `CANCELLED`), cancellationReason, a `@Version` field, and empty collections for line items, prescriptions and payments (the entities come in INC-12 and INC-13). Placeholder `getTotal()` and `getBalance()` return zero until INC-12.
  - `POST /api/appointments` (ADMIN): petId, vetId, dateTime, complaint. The status is `BOOKED`, and responsibleAdmin is the current user. Errors: pet id that does not exist returns 404; pet soft-deleted, or its owner soft-deleted, returns 409 per Assumption 16; vet missing, inactive or not a VET returns 400 or 404 (a 400 uses the existing `common.BadRequestException` from INC-07, no new type).
  - Pet lookup (from INC-05): `PetService.get` and `PetRepository.findByIdAndDeletedFalse` hide soft-deleted pets (404), and pets of a soft-deleted owner stay reachable by id with `deleted=false`. This increment adds `PetService.getIncludingDeleted(id)` in the `pet` package (404 only when no row exists, returns the pet whatever its flags), used by appointment creation and reused by INC-11 and INC-14. The service checks `pet.isDeleted()` and `pet.getOwner().isDeleted()` explicitly, inside the transaction because `open-in-view=false` and the owner is lazy. The appointment package imports only `Pet` and `PetService`.
  - `AppointmentResponse` pet and owner summaries (ids and names, no entities) are built inside the transaction so they work for soft-deleted pets and owners.
  - `GET /api/appointments/{id}` (ADMIN, or the assigned VET; another VET gets 403 per Assumption 9).
  - `GET /api/appointments` paginated with filters `from` and `to` (date range), `vetId`, `petId`, `status`. A VET is always restricted to their own appointments.
  - `PATCH /api/appointments/{id}/clinical-notes` (assigned VET only): anamnesis, diagnosis, examinationNotes. It is allowed only while the status is `CHECKED_IN`, `IN_PROGRESS` or `ON_HOLD`; otherwise 409. (This status check is the one place that the state machine in INC-10 will take over: this endpoint calls the state machine's `isEditable(status)` once it exists. In this increment use a temporary private constant, and INC-10 replaces it.)
  - The `AppointmentResponse` DTO includes `total` and `balance`.
- Completion criteria:
  - An ADMIN creates an appointment and the response shows status `BOOKED`, the pet, the vet, the responsible admin id and total 0 and balance 0.
  - A VET token on `POST /api/appointments` returns 403.
  - Vet A gets 403 on vet B's appointment, and 200 on their own. Vet A's list never contains vet B's appointments, even with `vetId=B`, which returns an empty page.
  - List filters by date range, vet, pet and status each return only matching rows (one test per filter).
  - Creating an appointment for a soft-deleted pet returns 409, and for an active pet whose owner is soft-deleted returns 409 (pet and owner created with unique data, owner soft-deleted via the owner service or repository). A non-existent pet id returns 404. Missing required fields return 400.
  - `GET /api/appointments/{id}` returns 200 with populated pet and owner summaries after the pet (and separately the owner) is soft-deleted directly in the database.
  - `./mvnw verify` passes.
- Covers: 3 (Appointment), 6.2, 5.10 (read), 7 (appointment create, read, list), Acceptance 3, 10 (read side)

### INC-10: Appointment state machine component with unit tests
- Status: completed
- Goal: Implement every transition rule and guard in one dedicated, framework-light component, fully unit tested, before it is wired to HTTP.
- Depends on: INC-09
- Scope:
  - `AppointmentStateMachine` in `appointment.statemachine` (a plain class or Spring `@Component` with no repositories and no web types). Public API: `Transition decide(AppointmentStatus current, AppointmentStatus target, TransitionContext ctx)` that returns the accepted `Transition` (kind: FORWARD, CANCEL or ROLLBACK, plus the edge) or throws `InvalidTransitionException` (409). Also `boolean isEditable(AppointmentStatus)` (CHECKED_IN, IN_PROGRESS, ON_HOLD; used by rule 5 and by the clinical-notes endpoint) and `boolean canAcceptPayments(AppointmentStatus)` (READY, Assumption 11).
  - `TransitionContext` (immutable record): actor role, actor employee id, assigned vet id, reason, diagnosis text, balance, petActive, ownerActive.
  - Javadoc or a table in the class documents every edge: from, to, role, guard, rollback rules (Assumption 10). Each edge is declared as data (for example an `EnumMap` of edges or a small `Edge` record) rather than as scattered `if` statements.
  - Edges and guards exactly as TASK.md section 4:
    - BOOKED to CHECKED_IN: ADMIN, pet and owner not deleted.
    - CHECKED_IN to IN_PROGRESS: assigned VET.
    - IN_PROGRESS to ON_HOLD: assigned VET and a reason.
    - ON_HOLD to IN_PROGRESS: assigned VET.
    - IN_PROGRESS to READY: assigned VET and a non-blank diagnosis.
    - READY to PAID: ADMIN and a balance that compares equal to zero (`compareTo(ZERO) == 0`).
    - PAID to CLOSED: ADMIN.
    - BOOKED and CHECKED_IN to CANCELLED: ADMIN and a reason.
    - The rollbacks of Assumption 10: ADMIN and a reason.
    - A terminal status has no outgoing edge.
  - Also expose `boolean isTerminal(AppointmentStatus)` (CLOSED, CANCELLED) and a way to get the non-terminal statuses (for example `Set<AppointmentStatus> openStatuses()`), so INC-14 can ask "has an open appointment" without hard-coding statuses in a query or service.
  - Replace the temporary private `NOTES_EDITABLE` set in `AppointmentService` (INC-09) with `AppointmentStateMachine.isEditable(status)` (inject the state machine) and delete the constant. This is the only production change outside the `statemachine` package, together with the PATCH order fix below. `Appointment.setStatus` and `setCancellationReason` stay package-private and get no new caller here (INC-11 is the only production caller).
  - Fix the check order of `PATCH /api/appointments/{id}/clinical-notes` (INC-09 review): 404 (missing appointment), then 403 (not the assigned VET), then 400 (all three fields null, "empty body"), then 409 (status not editable). Bean Validation 400s (size limits) still happen first, as they run before the service.
- Completion criteria (state machine tests are pure unit tests with no Spring context; the clinical-notes order tests use MockMvc and the source-scan test is plain JUnit):
  - A parameterized test covers all 8 x 8 (current, target) status pairs. Every allowed pair succeeds for the right role in a valid context, and every other pair throws `InvalidTransitionException`.
  - For each allowed edge there are tests for: the wrong role, a VET who is not the assigned one, and each guard failing (deleted pet, deleted owner, missing or blank reason, blank diagnosis, balance 0.01, balance -0.01 treated as not zero).
  - Rollback tests: each of the five rollbacks succeeds for an ADMIN with a reason and fails without a reason and for a VET. CLOSED and CANCELLED reject every target, including rollbacks.
  - Self-transitions (for example BOOKED to BOOKED) are rejected.
  - Tests for `isEditable`, `canAcceptPayments` and `isTerminal` for every status, and `openStatuses()` contains exactly the six non-terminal statuses.
  - Clinical-notes PATCH order (MockMvc): an empty body `{}` for a non-existent appointment returns 404; an empty body from a VET who is not assigned returns 403; an empty body from the assigned VET in an editable status returns 400; a valid body in BOOKED returns 409. The existing INC-09 notes tests (editable and non-editable statuses) still pass using the state machine.
  - Single authority check (a small JUnit test that scans the `.java` files under `src/main`, with an explicit allow-list): no class outside `com.tomas.vetclinic.appointment.statemachine` references an `AppointmentStatus` constant (for example `AppointmentStatus.READY`), except the initial `BOOKED` assignment when an appointment is created. The `NOTES_EDITABLE` constant no longer exists. The test stays in the build, so INC-11 to INC-14 must also go through the state machine.
  - `./mvnw verify` passes.
- Covers: 4 (all edges), 5.1, 5.2, 5.5 (status set), 8 (state machine unit tests for every allowed and forbidden transition), Acceptance 5 (logic), 6 (logic)

### INC-10a: Paging and sorting hardening for all list endpoints
- Status: completed
- Goal: Make a client-supplied `?sort=` or `?size=` safe on every paginated endpoint before the transition work starts (flagged in the INC-05, INC-08 and INC-09 reviews; moved here from INC-15 because it is a small change in the same `GlobalExceptionHandler`, and every later list or history endpoint then inherits it).
- Depends on: INC-09
- Scope:
  - `GlobalExceptionHandler`: map Spring Data `PropertyReferenceException` to 400 in the Assumption 4 format, with a message naming the unknown property. Check what actually surfaces per endpoint (it can come wrapped in `InvalidDataAccessApiUsageException` or `ConstraintViolation`-like exceptions) and map only the sort-related case, never every `InvalidDataAccessApiUsageException` (that would hide server bugs as 400).
  - The `@Query` based lists (`/api/audit-logs`, `/api/appointments`, and any other endpoint using a JPQL query with `Pageable`) may fail inside Hibernate instead of Spring Data. If mapping the exception is not reliable for them, add a small helper in `common` (for example `SortProperties.validate(Pageable, Set<String> allowed)`) that throws `BadRequestException` naming the property, and call it from those services with an explicit allow-list of sortable properties.
  - `application.properties`: `spring.data.web.pageable.max-page-size=100`.
  - Endpoints in scope (all that take a `Pageable`): `/api/employees`, `/api/owners`, `/api/pets`, `/api/owners/{ownerId}/pets` (if paginated), `/api/services`, `/api/medications`, `/api/audit-logs`, `/api/appointments`. `/api/search` is not paginated (Assumption 20) and is out of scope. Later paginated endpoints (pet history, INC-14) must reuse the same mechanism.
- Completion criteria:
  - `?sort=bogus` returns 400 with the Assumption 4 JSON shape and a message naming `bogus` on each of `/api/employees`, `/api/owners`, `/api/pets`, `/api/services`, `/api/medications`, `/api/audit-logs` and `/api/appointments` (a table-driven test, ADMIN token).
  - A valid sort still returns 200 (`/api/owners?sort=fullName,desc`, `/api/appointments?sort=dateTime,asc`, `/api/audit-logs?sort=id,asc`, `/api/pets?sort=name`).
  - `GET /api/owners?size=100000` returns `page.size` of at most 100, and the same for `/api/appointments` and `/api/audit-logs`.
  - A VET calling `/api/appointments?sort=bogus` also gets 400 (the sort check does not depend on the role filter).
  - `./mvnw verify` passes.
- Covers: Assumption 6 (paging), 8 (error format), Acceptance 1, 2

### INC-11: Transition endpoint, audit and rollback wiring
- Status: completed
- Goal: Expose the state machine over HTTP, apply status changes atomically with their audit entries, and enforce 409 behavior.
- Depends on: INC-10, INC-10a
- Scope:
  - `POST /api/appointments/{id}/transitions` with `{ "targetStatus", "reason" }`, roles ADMIN and VET (the state machine decides finer permissions). The VET-access rule for other vets' appointments (403) is checked first.
  - `AppointmentService.transition(...)`, transactional: it loads the appointment (locking or `@Version`), builds the `TransitionContext` (current balance, pet and owner deleted flags, actor), calls `decide`, updates the status (storing the cancellation reason for CANCELLED), and writes exactly one `AuditService.record` entry per accepted transition. The action is `STATUS_CHANGE` or `STATUS_ROLLBACK`, with old and new status and the reason included.
  - A rejected transition returns 409 and the status is unchanged. No audit row is written for a rejected transition.
  - An optimistic-lock conflict returns 409. `GlobalExceptionHandler` has no mapping for `ObjectOptimisticLockingFailureException` today (INC-09 review), so `Appointment.@Version` conflicts would return 500. Add the mapping to 409 in the Assumption 4 format with the message "The appointment was modified concurrently, reload and retry" (generic enough to also serve INC-12 and INC-13, which change the same aggregate). Also map `OptimisticLockingFailureException` subclasses only if they are not already covered.
  - `AppointmentService.transition` is the only production caller of `Appointment.setStatus` and `setCancellationReason` (both stay package-private), and it decides nothing about statuses itself: every decision comes from `AppointmentStateMachine` (the INC-10 source-scan test must still pass).
  - The response is the updated `AppointmentResponse`.
- Completion criteria (integration tests, MockMvc):
  - The full happy path BOOKED, CHECKED_IN, IN_PROGRESS, ON_HOLD, IN_PROGRESS, READY (diagnosis set), PAID, CLOSED succeeds with the right role at each step, and each step creates exactly one audit row (7 rows in total for 7 transitions plus none for the initial creation; the test asserts the exact count and the employee id on each).
  - CANCELLED from BOOKED and from CHECKED_IN succeeds with a reason, and returns 409 without one. The reason is stored in `cancellationReason`.
  - A VET attempting BOOKED to CHECKED_IN, an ADMIN attempting CHECKED_IN to IN_PROGRESS, and the wrong vet attempting IN_PROGRESS all return 409 or 403 as designed. A different VET on the appointment returns 403. In every case the status is unchanged and no audit row is added.
  - IN_PROGRESS to READY with an empty diagnosis returns 409. BOOKED to CHECKED_IN with a soft-deleted pet returns 409.
  - READY to PAID with a non-zero balance returns 409. This is covered fully in INC-13 once line items exist, and here it is covered with a test that stubs or sets up a non-zero state directly in the database.
  - ADMIN rollback READY to IN_PROGRESS with a reason returns 200 and writes one audit entry with action `STATUS_ROLLBACK`. Without a reason it returns 409. A VET attempting a rollback returns 409 or 403, and a rollback from CLOSED or CANCELLED returns 409.
  - Optimistic lock (handler): a test-only probe endpoint (in `src/test`, like `ErrorProbeController`) that throws `ObjectOptimisticLockingFailureException` returns 409 with the Assumption 4 shape and the message above.
  - Optimistic lock (real entity): a test loads the same appointment in two separate transactions (for example two `TransactionTemplate` blocks), commits a status change in the first, then saves the stale copy in the second and expects `ObjectOptimisticLockingFailureException` (proves `@Version` is effective). An HTTP-level test then forces a version mismatch (for example by bumping the `version` column through `JdbcTemplate` or the repository between the service's load and its flush, or by a barrier-based two-thread request) and expects 409, with the status unchanged and no audit row from the failed request. If a deterministic HTTP-level race is not feasible, record that in PROGRESS and keep the probe and the stale-write tests.
  - `./mvnw verify` passes.
- Covers: 4, 5.1, 5.2, 5.7 (status changes), 6.2, 6.3, 6.5, 7 (transition endpoint), Acceptance 5, 6 (partially, completed in INC-13), 8 (status part)

### INC-12: Line items, prescriptions, total and balance
- Status: completed
- Goal: Let the assigned VET record services, medications and prescriptions, and keep total and balance consistent with an audit trail.
- Depends on: INC-06, INC-11
- Scope:
  - `LineItem` entity: appointment, a service or a medication (exactly one, enforced in the service layer and with a DB check where portable), quantity (at least 1), unitPrice (copied from the price list at add time), performer (Employee).
  - `Prescription` entity: appointment, medication, dosage, frequency, courseDays (at least 1).
  - Endpoints (assigned VET only; ADMIN gets 403):
    - `POST /api/appointments/{id}/line-items`
    - `DELETE /api/appointments/{id}/line-items/{itemId}`
    - `POST /api/appointments/{id}/prescriptions`
    - `DELETE /api/appointments/{id}/prescriptions/{prescriptionId}`
    - Reads: line items and prescriptions are included in `AppointmentResponse`.
  - Add or remove is allowed only when `AppointmentStateMachine.isEditable(status)` is true (Rule 5); otherwise 409. The service never names a status constant, a `case <STATUS>` label or a status string (the state machine is the only authority). A line item or prescription ID that does not belong to the given appointment returns 404.
  - Check order for the four write endpoints (same as INC-10 clinical notes): Bean Validation 400, appointment 404, not the assigned VET 403, status not editable 409, then lookups of the referenced service, medication or performer (404 for a missing service or medication, 400 for an invalid performer).
  - `total = sum(quantity * unitPrice)` and `balance = total - sum(payments)` are derived (no column), computed from the collections inside the transaction. They replace the placeholders `Appointment.getTotal()` and `getBalance()` from INC-09 (the callers `AppointmentResponse` and `AppointmentService.transition` already use them, and the response is built inside the transaction because the collections are lazy). Both return `BigDecimal` at scale 2 (an empty appointment gives `0.00`), and callers compare with `compareTo`. Payments do not exist until INC-13, so here `balance` equals `total`; write `getBalance()` so that INC-13 only adds the payments term. Because `transition` already feeds `getBalance()` into the `TransitionContext`, the READY to PAID guard sees real line items from this increment on. The INC-11 happy-path test (no line items) must still pass unchanged. The stubbed test `AppointmentTransitionHooksTest.returns409WhenPayingWithANonZeroBalance` (Mockito spy forcing 25.50) is not touched here; INC-13 replaces it.
  - Adding a child row to an inverse (`mappedBy`) collection does not bump the parent's `@Version`. Line-item add and remove must force a version increment of the appointment (a repository lookup with `@Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)`, reused by INC-13), so a concurrent transition or payment on the same appointment gets the shared 409 "The appointment was modified concurrently, reload and retry" (no new message or handler).
  - Each line-item add and remove writes exactly one audit entry (`LINE_ITEM_ADDED` or `LINE_ITEM_REMOVED`) with the old and new total. Prescriptions write no audit entry (Assumption 13). Audit format, shared with INC-13 through one small package-private formatter in the `appointment` package (for example `AuditValues.totals(total, balance)`): `entityType` `APPOINTMENT` and `entityId` the appointment id (the same keys as the INC-11 status entries, so one filter shows the whole appointment history), `oldValue` and `newValue` are plain text `total=<amount>, balance=<amount>` with `BigDecimal.toPlainString()` at scale 2 (for example `total=50.00, balance=50.00`). `AuditService.record` is called inside the same `@Transactional` service method as the change, after the line item is flushed and the new total is computed (it is `MANDATORY`, so it cannot run outside).
  - Stronger single-authority scan (test-only, small): extend `StatusAuthorityTest` (or add a sibling) so that, besides `AppointmentStatus.<CONSTANT>`, it flags in `src/main` outside `appointment.statemachine` (a) a `case <STATUS_NAME>` switch label and (b) a string literal (including JPQL in `@Query` and text blocks) that contains a whole-word status name (`BOOKED`, `CHECKED_IN`, `IN_PROGRESS`, `ON_HOLD`, `READY`, `PAID`, `CLOSED`, `CANCELLED`), for example `valueOf("READY")` or `status not in ('CLOSED','CANCELLED')`. It uses an explicit allow-list (empty if nothing legitimate is found, any entry with a comment saying why) and a self-test with sample sources proving each pattern is caught and that comments are ignored. INC-13 and INC-14 must keep it green.
  - Price-list delete guard (INC-06 deletes are hard deletes answered with 204, and today the 409 only comes from catching `DataIntegrityViolationException` around delete plus flush). Add an explicit reference check before deleting: a service is referenced by line items, a medication by line items and prescriptions (repository `existsBy...` queries added to the line item and prescription repositories, called from `ServiceItemService` and `MedicationService` through those repositories or a small query in `catalog`; keep the dependency direction acyclic). A referenced item returns 409 with a message naming the code or SKU. Keep the existing `DataIntegrityViolationException` catch as the race fallback, and keep the INC-06 temporary-FK-table test only if it still compiles and passes (otherwise replace it by the tests below).
  - The "exactly one of `serviceId` or `medicationId`" violation returns 400 through Bean Validation on the request record or through the existing `common.BadRequestException` (added in INC-07). No new exception type.
- Completion criteria:
  - Adding a service line item (price 50.00, quantity 2) and a medication (sale price 10.00, quantity 3) gives total 130.00 and balance 130.00 in the response and on a fresh GET.
  - The unit price is copied: after the service price is changed to 80.00 by an ADMIN, the existing item still shows 50.00 and the total is unchanged. A new item uses 80.00.
  - Removing an item recalculates the total, and each add and remove creates exactly one audit row (`entityType` `APPOINTMENT`, `entityId` the appointment id, acting employee set) whose old and new values equal the exact strings `total=<amount>, balance=<amount>` before and after (for example `total=0.00, balance=0.00` to `total=100.00, balance=100.00`). A test makes `AuditService.record` fail (spy, as in INC-11) and shows the line item is not persisted (the add rolls back with its audit entry).
  - `total` and `balance` have scale 2 in the JSON (`0.00`, not `0`), and the appointment `version` in the response increases after each add and remove.
  - With a real line item on a READY appointment (total above zero, no payments yet), `READY` to `PAID` returns 409 and the status stays READY.
  - The strengthened status scan passes on the current `src/main`, and its self-test shows it catches `case READY:`, a JPQL literal such as `"... status in ('CLOSED')"` and `valueOf("READY")` outside the state machine package.
  - Adding in status BOOKED, READY, PAID, CLOSED or CANCELLED returns 409 for line items and prescriptions, with no audit row. In CHECKED_IN, IN_PROGRESS and ON_HOLD it succeeds.
  - A line item with both or neither of `serviceId` and `medicationId` returns 400. A quantity of 0 returns 400.
  - Another VET and the ADMIN get 403.
  - Deleting a service that is used by a real line item returns 409 and the service still exists. Deleting a medication used by a real line item returns 409, and deleting a medication used only by a prescription returns 409 (each through the real endpoints, not a temporary table). An unreferenced service and medication still delete with 204. After the line item or prescription is removed, the delete succeeds with 204.
  - A prescription is created and removed, and appears in the appointment response.
  - `./mvnw verify` passes.
- Covers: 3 (LineItem, Prescription), 5.3, 5.5, 5.6, 5.7 (total changes), 5.10, 6.3, 7 (line items and prescriptions), Acceptance 7, 8 (line item part), 10 (modify side)

### INC-13: Payments and the PAID guard
- Status: completed
- Goal: Register payments against the balance and enforce the zero-balance rule end to end.
- Depends on: INC-12
- Scope:
  - `Payment` entity: appointment, amount (positive, scale 2), date (the `LocalDate` of registration from the injectable `Clock`).
  - `POST /api/appointments/{id}/payments` (ADMIN only) with `{ "amount" }`. Allowed only when `AppointmentStateMachine.canAcceptPayments(status)` (READY, Assumption 11; the service never names a status constant, `case` label or status string, and the strengthened scan from INC-12 stays green), otherwise 409. The amount must be greater than 0 (400) and at most the current balance (409; when the balance is zero or negative every payment is rejected). The payment and its audit entry (`PAYMENT_REGISTERED`) are written in one `@Transactional` service method, with `AuditService.record` called after the payment is flushed. Audit format is the one from INC-12 (same formatter): `entityType` `APPOINTMENT`, `entityId` the appointment id, `oldValue` and `newValue` of the form `total=<amount>, balance=<amount>` before and after the payment (the total is unchanged, the balance drops).
  - `GET /api/appointments/{id}/payments` (ADMIN, or the assigned VET): a plain list ordered by id, not paginated (an appointment has few payments), so no sort mechanism is needed; if it is made paginated anyway it must call `SortProperties.validate` with an allow-list. Payments are also embedded in `AppointmentResponse`.
  - The balance now includes payments: `Appointment.getBalance()` (written in INC-12 as `total` with the payments term left for here) becomes `total - sum(payments)`, scale 2, compared with `compareTo`. It can be negative after a rollback and a line-item removal (payments are never deleted, Assumption 10); no refund feature is added, and a negative or zero balance simply rejects further payments and blocks READY to PAID until the total is raised again.
  - The READY to PAID guard reads the real balance. The stubbed test `AppointmentTransitionHooksTest.returns409WhenPayingWithANonZeroBalance` (spy forcing balance 25.50 on the state machine) is deleted or rewritten as a real-data test (line items and a partial payment, no Mockito spy on the state machine) in this increment, not left alongside a real one. `theServiceHandsTheCurrentSituationToTheStateMachine` (captures the real context) stays and is adapted if needed.
  - Concurrency safety: the payment registration loads the appointment with the INC-12 `OPTIMISTIC_FORCE_INCREMENT` lookup (adding a `Payment` row does not bump the appointment `@Version` by itself), so two concurrent payments, or a payment racing a line-item change or a transition, cannot together exceed the balance. A lost race returns the shared 409 "The appointment was modified concurrently, reload and retry" (no new handler or message).
- Completion criteria:
  - Total 130.00: a payment of 100.00 gives balance 30.00. Then a payment of 30.01 returns 409, and 30.00 gives balance 0.00. Each payment creates exactly one audit row with the acting employee, action `PAYMENT_REGISTERED`, and old and new values equal to the exact strings `total=130.00, balance=130.00` and `total=130.00, balance=30.00` (and so on). A test makes `AuditService.record` fail (spy) and shows the payment is not persisted.
  - Concurrency, deterministic HTTP-level test using the INC-11 technique (a version bump committed in a `REQUIRES_NEW` transaction between the service's load and its flush): the request returns 409 with the shared message, no payment row and no audit row are added, and the balance is unchanged. If it is not feasible, record that in PROGRESS and keep a stale-write repository-level test.
  - No stubbed balance remains: the old Mockito-spy test for READY to PAID with a non-zero balance is gone (deleted or rewritten with real line items and payments), and a search of `src/test` finds no spy that forces `getBalance`.
  - After a rollback READY to IN_PROGRESS of a fully paid appointment and the removal of a line item, the balance is negative and a further payment returns 409.
  - An amount of 0 or a negative amount returns 400. A payment in IN_PROGRESS or PAID returns 409.
  - READY to PAID with balance 30.00 returns 409 and the status stays READY. After paying in full, READY to PAID returns 200, and PAID to CLOSED returns 200.
  - A VET gets 403 on `POST` payments.
  - A test for the invariant: after a mixed sequence of line-item adds, removes and payments, the `total` and `balance` in the response equal values computed independently from the line-item and payment rows.
  - An ADMIN rollback PAID to READY keeps the payments, and the balance stays 0.
  - `./mvnw verify` passes.
- Covers: 3 (Payment), 5.3, 5.4, 5.7 (payments), 6.4, 7 (payments), Acceptance 6, 7, 8 (payment part)

### INC-14: Owner soft-delete guard and pet history
- Status: completed
- Goal: Enforce rule 9 and make sure that history survives soft deletion, via the pet history endpoint.
- Depends on: INC-13
- Scope:
  - `OwnerService.softDelete` (hook from INC-04) rejects with 409 when any pet of the owner has an appointment whose status is not `CLOSED` or `CANCELLED` (repository `exists` query). The set of open statuses comes from the state machine (`openStatuses()` / `isTerminal`, INC-10), passed to the query as a parameter (for example `status in :openStatuses`), so no status constants, `case` labels or status strings in JPQL are hard-coded outside the state machine (the INC-10 source-scan test and the stronger scan added in INC-12 must still pass). The query looks at all pets of the owner including soft-deleted pets. The same guard is not required for pet deletion (not listed in TASK.md; recorded as a gap, see Traceability notes), but pet soft delete must not break existing appointments.
  - `GET /api/pets/{petId}/history` (ADMIN, VET): all appointments of the pet, newest first, with diagnosis, anamnesis, line items and prescriptions, paginated, and the service must call `SortProperties.validate(pageable, SORTABLE)` first (INC-10a, `common`) with its own allow-list of the sortable appointment properties (for example id, dateTime, status, createdAt) before any VET restriction or query; an unknown or nested `?sort=` (`bogus`, `owner.password`) returns 400 naming the property, a size above 100 is capped by the existing customizer, with one test for each. Tests never assume a page holds more than 100 rows. It loads the pet with `PetService.getIncludingDeleted` (added in INC-09), not `PetService.get` (which returns 404 for a soft-deleted pet and would break history). It works for soft-deleted pets and for pets of soft-deleted owners (returns the history; only a non-existent pet returns 404). Building the response must not touch lazy associations outside the transaction (`open-in-view=false`). A VET sees only their own appointments (Assumption 9).
  - Confirm that `GET /api/appointments` and `GET /api/appointments/{id}` still return appointments whose pet or owner is soft-deleted, with the pet and owner summaries populated.
- Completion criteria:
  - Soft-deleting an owner whose pet has a BOOKED, CHECKED_IN, IN_PROGRESS, ON_HOLD, READY or PAID appointment returns 409 and the owner stays active (one assertion per status, parameterized).
  - Soft-deleting an owner whose pets have only CLOSED or CANCELLED appointments (or none) returns 200 with the owner body (INC-04 convention).
  - After that, the owner and pets are absent from `GET /api/owners`, `GET /api/pets` and `GET /api/search`, but `GET /api/pets/{id}/history` still returns the past appointments with diagnoses and prescriptions, and `GET /api/appointments/{id}` returns 200.
  - A soft-deleted pet (deleted directly) still shows in the history and in the appointment list. The history of an active pet whose owner is soft-deleted returns 200, and the history of a non-existent pet id returns 404.
  - An owner with a soft-deleted pet that still has an open appointment cannot be soft-deleted (409).
  - A VET sees in the history only their own appointments of the pet.
  - `GET /api/pets/{id}/history?sort=bogus` returns 400 naming `bogus` (ADMIN, and also a VET), `?sort=owner.password` returns 400, and `?size=100000` gives `page.size` of at most 100.
  - The open-appointment query takes its statuses as a parameter from `openStatuses()` (no status string in the JPQL), and `StatusAuthorityTest` including the INC-12 scan passes.
  - `./mvnw verify` passes.
- Covers: 5.8, 5.9, 6.6, 7 (pet history), Acceptance 9, 10 (history)

### INC-15: End-to-end flows, authorization sweep and test hygiene
- Status: completed
- Goal: Prove with black-box tests that the whole system satisfies the acceptance criteria together (flows, authorization, audit consistency), and clean up test-suite fragility. No new production behavior except where a sweep exposes a bug.
- Depends on: INC-14
- Scope:
  - Test classes go in `src/test/java/com/tomas/vetclinic/e2e` (or `appointment`), reusing `TestUsers` and `AppointmentSeeder`. Flow tests make real MockMvc calls. Each flow creates its own uniquely named data (random phone, UUID names, own vets) and never asserts global counts.
  - Flow 1 (main story, one test): an ADMIN created through `TestUsers` logs in through `POST /api/auth/login`; the ADMIN creates a VET through `POST /api/employees`, and the VET logs in; create owner, pet, a service and a medication; book (`POST /api/appointments`); check in; the VET starts, records clinical notes (PATCH) with anamnesis and diagnosis, adds a service line item and a medication line item, adds a prescription, puts the visit ON_HOLD with a reason and resumes it, moves it to READY; mid-flow `DELETE /api/owners/{id}` returns 409 (open appointment); the ADMIN registers two partial payments (balance reaches 0.00), moves to PAID, then CLOSED; then the owner delete returns 200, the owner and pet are gone from `/api/owners`, `/api/pets` and `/api/search`, and `GET /api/pets/{id}/history` and `GET /api/appointments/{id}` still return the appointment with diagnosis, line items, prescription and payments. A search by phone, chip, owner name and pet name finds the owner and pet before the delete. A helper asserts that no response body in the flow contains `passwordHash` or `password`.
  - Flow 2 (cancellation): cancel from BOOKED and from CHECKED_IN with a reason (409 without one), reason stored, CANCELLED rejects every further transition including rollbacks, the owner can then be soft-deleted.
  - Flow 3 (rollback): ADMIN rolls back READY to IN_PROGRESS and PAID to READY with a reason (200, `STATUS_ROLLBACK` audit rows); without a reason 409; the VET attempting a rollback gets 409; CLOSED rejects a rollback. A line item removed after a payment makes the balance negative and a further payment 409 (end-to-end version of INC-13 behavior, one short test).
  - Audit consistency (inside Flow 1, one assertion block): `GET /api/audit-logs?entityType=APPOINTMENT&entityId=<id>` (ADMIN) returns exactly one row per status change, line-item add and remove, and payment made in the flow (no rows for prescriptions or clinical notes, Assumption 13), the count is derived from a list of the actions the test performed, each row has a non-null `employeeId` that equals the acting user and a non-null `timestamp`, and the actions and old/new values match the formats of INC-11 to INC-13.
  - Authorization sweep (table-driven, `@ParameterizedTest` with `@MethodSource`): one row per business endpoint with `(HTTP method, path template, valid sample body, allowed roles)`. The table covers every current endpoint: `/api/auth/login` (public, excluded from the 401 check), `/api/employees` (POST, GET list, GET, PUT, DELETE), `/api/owners` (POST, GET list, GET, PUT, DELETE), `GET /api/owners/{ownerId}/pets`, `POST /api/owners/{ownerId}/pets`, `/api/pets` (GET list, GET, PUT, DELETE), `GET /api/pets/{petId}/history`, `/api/services` and `/api/medications` (POST, GET list, GET, PUT, DELETE each), `GET /api/search`, `GET /api/audit-logs`, `POST/GET /api/appointments`, `GET /api/appointments/{id}`, `PATCH .../clinical-notes`, `POST .../transitions`, `POST/DELETE .../line-items`, `POST/DELETE .../prescriptions`, `POST/GET .../payments`. Per row: no token gives 401 with the JSON error body, and a VET token gives 403 on every ADMIN-only row (and on the VET-only rows for an ADMIN: clinical notes, line items, prescriptions). Rows send a syntactically valid body and existing or arbitrary ids, because argument validation (400) runs before method security. A completeness test enumerates `RequestMappingHandlerMapping` handler methods of the `com.tomas.vetclinic` main controllers (excluding `/test-errors/**`, `/test-security/**` and `/actuator/**`) and fails when one is not in the table, so a future endpoint cannot be forgotten.
  - VET isolation sweep (one real appointment assigned to vet A, requests by vet B): `GET /api/appointments/{id}`, `GET .../payments`, `PATCH .../clinical-notes`, `POST .../transitions`, `POST/DELETE .../line-items`, `POST/DELETE .../prescriptions` return 403 and change nothing (status, version and audit row count unchanged); `GET /api/appointments` and `GET /api/pets/{petId}/history` return only vet B's own rows (an empty `content` here); vet A still gets 200 or the expected success on its own rows.
  - Probe controllers decision, fixed here: keep `ErrorProbeController` (`/test-errors/**`) and `SecurityProbeController` (`/test-security/**`) because `GlobalExceptionHandlerTest` and `SecurityIntegrationTest` still use them. They are in `src/test`, not in the jar, and are excluded from the sweep. Record this in PROGRESS. A small test asserts that no class under `src/main` maps a path starting with `/test-`.
  - Exposure checks (one small test class): unauthenticated `GET /h2-console` and `GET /actuator/env` do not return 200 (401), with an ADMIN token the H2 console path is 404 (`spring.h2.console.enabled=false`); the 500 body of the existing `/test-errors/unexpected` probe has no stack trace, class name or `Exception` text (assert if `GlobalExceptionHandlerTest` does not already).
  - Paging re-check: add rows to the table-driven `PagingAndSortingHardeningTest` for `GET /api/pets/{petId}/history` (`?sort=bogus` gives 400, `?size=100000` gives `page.size` of at most 100; ADMIN token, existing pet). A completeness test enumerates handler methods with a `Pageable` parameter and fails if one is not in that table (the 8 `SortProperties.validate` call sites, in audit, owner, employee, appointment (list and history), pet, medication and service services, already cover every list that exists today). The payments list is deliberately unpaginated.
  - N+1 guard (one test, `spring.jpa.properties.hibernate.generate_statistics=true` through `@SpringBootTest(properties = ...)` or `@DynamicPropertySource`): the number of prepared statements for `GET /api/appointments` and for `GET /api/pets/{petId}/history` with 12 appointments, each with a line item, a prescription and a payment, equals the count with 3 such appointments (both pages are below `default_batch_fetch_size=50`), proving the cost is not per row. If the extra Spring context is too slow (more than about 15 s), record that in PROGRESS and keep it.
  - Prescription concurrency (one test, same hook technique as the INC-13 tests in `AppointmentTransitionHooksTest`): a version bump committed in a `REQUIRES_NEW` transaction between the service's load and flush of `POST .../prescriptions` returns the shared 409 message and adds no prescription. If the existing spies cannot hook the prescription path, record why in PROGRESS and skip it.
  - Test hygiene: rewrite the global assertions in `SearchControllerTest.likeWildcardsInTheQueryAreTreatedAsLiterals` (`q=%` expecting empty `owners` and `pets`, lines around 230) so they assert only on the uniquely named records the test created (for example `q=%<token>` and `q=Wildcard_Owner <token>` do not return the test's owner; a lone `%` or `_` is not asserted to return an empty result). Then grep `src/test` for assertions that assume an empty table, a global count, or a page holding more than 100 rows (`hasSize(0)` on a shared list without a narrowing filter, `size=200` or larger, `totalElements` equal to a constant) and fix each one found. Two test classes must not share the same date window for unfiltered range queries. Finally run `./mvnw verify -Dsurefire.runOrder=reversealphabetical` once and fix any order dependence it reveals (the final gate in INC-16 repeats the run).
  - Not in scope here: anything listed under INC-16, README (TASK.md does not ask for one).
- Completion criteria:
  - Flow 1, 2 and 3 pass, including the audit consistency assertions and the "no `password` field in any response" helper.
  - The authorization sweep passes for every row (401 without token, 403 for the wrong role), and the completeness test passes on the real mappings; a plain-JUnit self-test of the completeness check with a fake mapping list that has one endpoint missing from the table shows it fails and names that endpoint.
  - The VET isolation sweep passes with status, version and audit count unchanged after every rejected request.
  - The probe controllers are kept, the decision is in PROGRESS, and the `/test-` mapping check passes; the exposure checks pass.
  - `PagingAndSortingHardeningTest` includes the pet history rows and the `Pageable` completeness test passes.
  - The N+1 test passes (statement count for 12 rows equals the count for 3 rows) and the prescription race test returns 409 (or the recorded reason for skipping it).
  - No assertion in `SearchControllerTest` depends on the table being empty or on other tests' data, and the hygiene grep finds no remaining global assumptions.
  - `./mvnw verify` and `./mvnw verify -Dsurefire.runOrder=reversealphabetical` both pass.
- Covers: 6 (all flows), Acceptance 3, 5, 8, 9, 10 (cross-feature verification), 11

### INC-16: Security and employee hardening, final gate
- Status: completed
- Goal: Close the Medium review findings carried from INC-02 and INC-03 and run the final acceptance gate.
- Depends on: INC-15
- Scope:
  - Login timing side channel (INC-02 review): `AuthService` skips BCrypt for unknown or inactive users. Always run one `PasswordEncoder.matches` per login attempt, against a precomputed dummy BCrypt hash (generated once at startup with the same encoder so the cost factor matches) when the user is unknown or inactive, so the response time does not reveal whether the username exists. The result for an unknown or inactive user is always a failed login. All failures keep the same 401 body.
  - Committed dev defaults (INC-02 review): tests run with no profile and the main `application.properties` (they cannot override the JWT secret, see PROGRESS INC-02), so the check must not depend on a test profile. Add a startup validator in `security` that fails the context when the `prod` profile is active and `app.jwt.secret` or `app.bootstrap.admin.password` still equals the committed dev default. Keep the dev defaults themselves unchanged. A short comment in `application.properties` says that `prod` requires overriding both.
  - Last-admin guard (INC-03 review): `EmployeeService.update` and the DELETE (deactivation) must never leave the system without an active ADMIN. Reject with 409 (`BusinessRuleException`, clear message) when the change would demote or deactivate the last active ADMIN (use a repository count of active ADMINs), and when an ADMIN changes their own role (`CurrentUser.id()`). Changing one's own username stays allowed while the account remains an active ADMIN. The existing self-deactivation guard stays.
  - Final gate (no new code): coverage gate, reverse-order run, clean build and manual start.
  - Decided not to do (recorded in Gaps and notes): owner-delete versus appointment-creation race, `@AssertTrue` field-name polish, README.
- Completion criteria:
  - Login timing: a test with a spy or counting `PasswordEncoder` shows `matches` is called exactly once for an unknown username, an inactive employee and a wrong password, and the three 401 bodies are identical apart from `timestamp`; a valid login still returns 200 and a token.
  - Prod validator: a context-runner or unit test with the `prod` profile and the default secret fails with a message naming `app.jwt.secret`; same for the default admin password; with both overridden (secret of at least 32 bytes) the validator accepts; without the `prod` profile the defaults are accepted. The normal test suite context is unaffected.
  - Last-admin guard: an ADMIN changing their own role to VET via PUT returns 409 and the role is unchanged. Demoting or deactivating an ADMIN via PUT, and deactivating via DELETE, returns 409 when that employee is the only active ADMIN (data unchanged; set up by deactivating other active admins in the test, or at repository level), and the message names the rule. With two active ADMINs, an ADMIN demoting the other one returns 200. An ADMIN can still change their own username and fullName (200).
  - `./mvnw clean verify` passes.
  - `./mvnw verify -Pcoverage` passes with the 80% line gate (current coverage is about 98%).
  - `./mvnw verify -Dsurefire.runOrder=reversealphabetical` passes (order independence of the whole suite including the new tests).
  - Starting the app (`./mvnw spring-boot:run`) and calling `GET /actuator/health` returns `UP`, and `POST /api/auth/login` with the seeded ADMIN (`admin` / `admin123`) returns a token (manual check recorded in PROGRESS).
- Covers: 8 (Spring Security JWT, error format), Acceptance 1, 2, 3 (final verification), INC-02 and INC-03 review findings

---

## Traceability

| # | Acceptance criterion | Increment(s) |
|---|---|---|
| 1 | `./mvnw verify` builds and all tests pass | INC-01 through INC-16 (every increment ends green; final check in INC-16) |
| 2 | Application starts and `/actuator/health` returns `UP` | INC-01, INC-02 (stays public), INC-16 (manual start check) |
| 3 | Unauthenticated requests return 401; a VET on ADMIN-only endpoints gets 403 | INC-02, INC-03, INC-04, INC-05, INC-06, INC-08, INC-09, INC-13, INC-15 (sweep over every endpoint) |
| 4 | Invalid owner or pet data (blank name, duplicate phone or chip) returns 400 or 409 with a clear message | INC-01 (error format), INC-04, INC-05; also INC-03 and INC-06 for employees, services and medications |
| 5 | Allowed transitions succeed for the right role; every other transition returns 409 and leaves the status unchanged | INC-10 (rules and unit tests), INC-11 (HTTP behavior), INC-15 |
| 6 | Moving to `PAID` with a non-zero balance returns 409 | INC-10 (guard), INC-11 (wiring), INC-13 (real balance) |
| 7 | Total and balance always consistent with line items and payments | INC-12, INC-13 (invariant test) |
| 8 | Each status change and each total change creates exactly one audit entry with employee and timestamp | INC-08 (infrastructure), INC-11 (status), INC-12 (line items), INC-13 (payments), INC-15 (consistency test) |
| 9 | A soft-deleted owner or pet is not in listings or search, but past appointments remain in pet history and appointment endpoints | INC-04, INC-05, INC-07, INC-14 |
| 10 | A VET cannot read or modify another vet's appointment | INC-09 (read), INC-11 (transitions), INC-12 (modify), INC-14 (history), INC-15 (sweep) |
| 11 | Search by phone, chip number, owner name or pet name returns the matching active records | INC-07 |

### Business rules and requirement mapping

| Requirement | Increment(s) |
|---|---|
| 5.1 One state machine component | INC-10, INC-11 |
| 5.2 Unlisted transitions rejected | INC-10, INC-11 |
| 5.3 Total and balance formulas | INC-12, INC-13 |
| 5.4 Payment positive and not above balance | INC-13 |
| 5.5 Line items and prescriptions only in CHECKED_IN, IN_PROGRESS, ON_HOLD | INC-10, INC-12 |
| 5.6 Unit price copied at add time | INC-12 |
| 5.7 Audit for status changes and total changes | INC-08, INC-11, INC-12, INC-13 |
| 5.8 Soft delete of owners and pets | INC-04, INC-05, INC-14 |
| 5.9 No owner soft delete with open appointments | INC-14 |
| 5.10 VET only sees and modifies own appointments | INC-09, INC-11, INC-12, INC-14, INC-15 |
| Section 7 CRUD for owners, pets, employees, services, medications | INC-03, INC-04, INC-05, INC-06 |
| Section 7 appointment endpoints (create, read, list and filters, line items, prescriptions, payments, transitions) | INC-09, INC-11, INC-12, INC-13 |
| Section 7 search, pet history, audit log, authentication | INC-07, INC-14, INC-08, INC-02 |
| Section 8 indexes (owner phone, pet chip, pet name) | INC-04, INC-05 |
| Section 8 state machine unit tests for every allowed and forbidden transition | INC-10 |
| Section 8 H2, portable schema, JWT, error format | INC-01, INC-02, INC-10a (sort and page-size errors), INC-11 (optimistic lock 409) |

### Gaps and notes

- Every acceptance criterion and business rule maps to at least one increment. No requirement is left unmapped.
- TASK.md is silent on the following points. They are decided in Assumptions and not added as features:
  - Whether pet soft delete is blocked by open appointments. Only owner deletion is guarded (rule 9).
  - The enumerated values of pet sex.
  - Who may register payments and in which status.
  - The exact definition of rollback targets.
  - Whether VET sees other vets' history for a pet.
  - Employee deletion semantics.
- Known limitations, decided in the INC-15 forward validation (not fixed, not required by TASK.md):
  - Owner soft delete versus appointment creation race: the rule-9 guard is a check-then-act without a lock, so a concurrent `POST /api/appointments` for a pet of an owner being deleted can leave a soft-deleted owner with a BOOKED appointment (history and appointment endpoints still work for it, and check-in is blocked by the state machine guard). Fixing it needs a lock or `@Version` on the owner row shared by `OwnerService` and `AppointmentService` (a new cross-package dependency, a thread-based test on H2) for a rare admin-only race, so it is left out.
  - Pet soft delete is not guarded by open appointments (TASK.md silent, see above).
  - `GET /api/audit-logs` accepts `sort` but the order is fixed (newest first); a client sort is only a tie-breaker.
  - The payment date is the UTC date from the injectable `Clock` (the clinic's local zone is UTC-3), so an evening payment can carry the next day's date. Documented and tested in INC-13.
  - The 400 for a VET-only specialization violation reports `details.field = "specializationAllowed"` (the `@AssertTrue` method name), not `specialization`. Cosmetic, left as is.
  - `ServiceItemRepository.isReferenced` and `MedicationRepository.isReferenced` return a primitive `boolean`, and a row deleted between `get()` and the check is an untested race; the `DataIntegrityViolationException` fallback remains.
  - `OwnerService` needs an `OpenAppointmentChecker` bean, so a future slice test of the owner package must provide a mock one (all current tests are `@SpringBootTest`).
  - Over-long lines in `Appointment.java` and `AppointmentResponse.java` are cosmetic and not reformatted.
  - There is no `README.md`; TASK.md does not ask for one and CLAUDE.md holds the commands.
  - The test-only probe controllers (`/test-errors/**`, `/test-security/**`) are kept on purpose (INC-15), they live in `src/test` and are not in the jar.


## Plan changelog

| Date | Increment | Change | Reason |
|---|---|---|---|
| 2026-12-24 | INC-03 | Explicit duplicate-username check with a clear 409 message; DTO built from an explicit field list (no `passwordHash`); self-deactivation uses `CurrentUser.id()`; tests must not assume an empty employees table (seeded admin, shared context) | INC-01 review (generic 409 for constraint violations), `Employee.passwordHash` has a public getter, seeded admin from INC-02 |
| 2026-12-24 | INC-04 | Explicit duplicate-phone check (counts soft-deleted owners) with a clear message | INC-01 review: `DataIntegrityViolationException` gives only a generic 409; Acceptance 4 needs a clear message |
| 2026-12-24 | INC-05 | Explicit duplicate-chip check (counts soft-deleted pets, skipped for null chip) with a clear message | Same as INC-04 |
| 2026-12-24 | INC-06 | Explicit duplicate code and SKU checks with a clear message | Same as INC-04 |
| 2026-12-24 | INC-08 | Adds the `Clock` bean (none exists) and a test helper to set a JWT-based security context for service-level tests | `CurrentUser` reads the JWT principal; no `Clock` was created in INC-01 or INC-02 |
| 2026-12-24 | Assumption 6 | Page JSON shape stated explicitly: `VIA_DTO` serialization, `content` plus `page{size,number,totalElements,totalPages}` | INC-03 raw `Page` serialization logs a Spring Data WARN with no stable JSON guarantee |
| 2026-12-24 | INC-04 | Depends on INC-03 too; adds the one-time `VIA_DTO` page serialization config in `common` and adapts the employee list tests; soft delete answers 200 with body; new completion criteria for the page shape and the 200 delete | Decide page serialization once before the list increments; follow INC-03 DELETE convention |
| 2026-12-24 | INC-05, INC-14 | Soft delete of pets and owners answers 200 with body instead of 204 (INC-14 criterion fixed accordingly) | Consistency with INC-03 DELETE (200 with body) |
| 2026-12-24 | INC-15 | Added last-admin guard (reject demoting or deactivating the last active ADMIN, and self role change) with tests; optional `specialization` field-name polish | INC-03 review Medium finding; INC-03 note on `specializationAllowed` |
| 2026-12-24 | INC-09 | Pet lookup via new `PetService.getIncludingDeleted`; missing pet is 404, soft-deleted pet or soft-deleted owner is 409; responses built inside the transaction; new criteria for a soft-deleted owner with an active pet and for GET with a deleted pet or owner | INC-05: `PetService.get` hides soft-deleted pets, pets of a soft-deleted owner remain reachable by id and updatable, owner is lazy with `open-in-view=false` |
| 2026-12-24 | INC-14 | History and owner guard use the include-deleted pet lookup; guard counts soft-deleted pets; criteria for history of an active pet of a soft-deleted owner, 404 for unknown pet, and open appointment of a soft-deleted pet | INC-05 decisions (`PetService.get` is 404 for deleted pets; pets of deleted owners stay reachable) |
| 2026-12-24 | INC-15 | Map unknown sort property (`PropertyReferenceException`) to 400 and cap page size at 100, with tests on two list endpoints | INC-05 review Medium finding: client-controlled `?sort=` likely returns 500 |
| 2026-12-24 | INC-15 | Deliberate decision on the two test probe controllers (both still used by tests); added login timing fix and a `prod`-profile startup check for the default JWT secret and admin password, with tests | INC-02 review Medium findings; tests cannot override the JWT secret (INC-02 deviation from Assumption 2 and 19, which stay as written for history) |
| 2026-12-24 | Assumption 20 | New: search is not paginated, lists capped at 50 with no truncation flag; `owners[].pets` is the owner's full active pet list | INC-07 review Medium findings (1) and (2); simplest option chosen over a `truncated` flag |
| 2026-12-24 | INC-12 | Explicit reference check before price-list delete (services: line items; medications: line items and prescriptions), DataIntegrityViolation catch kept as race fallback, tests through real line items and prescriptions for both; "exactly one of serviceId or medicationId" uses Bean Validation or existing `common.BadRequestException` | INC-06 delivered hard delete with 204 and only the FK-catch 409 (tested with a temporary table); INC-07 added `BadRequestException` |
| 2026-12-24 | INC-09 | Note: a 400 for an invalid vet reuses `common.BadRequestException` | INC-07 added the shared 400 type |
| 2026-12-24 | INC-15 | Added test-hygiene item: remove global assertions (such as `q=%` returning empty) from `SearchControllerTest` | INC-07 review low finding; tests share one context and database |
| 2026-12-24 | INC-10 | Replaces `NOTES_EDITABLE` with `isEditable`; adds `isTerminal` and `openStatuses()`; fixes clinical-notes PATCH check order to 404, 403, 400, 409 with MockMvc tests; adds a source-scan test that no class outside the state machine references status constants (except initial BOOKED) | INC-09 review (PATCH order); CLAUDE.md rule that status rules live only in the state machine; INC-09 left a temporary constant |
| 2026-12-24 | INC-10a | New small increment before INC-11: unknown `?sort=` to 400 and page-size cap 100 for all paginated endpoints (employees, owners, pets, services, medications, audit logs, appointments) | Flagged in INC-05, INC-08 and INC-09 reviews; cheap, touches the same `GlobalExceptionHandler` INC-11 changes, and later list endpoints inherit it, so it is better done now than in INC-15 |
| 2026-12-24 | INC-11 | Depends on INC-10a too; adds the `ObjectOptimisticLockingFailureException` to 409 mapping with probe, stale-write and HTTP-level tests; states that `AppointmentService.transition` is the only production caller of `setStatus` and `setCancellationReason` | INC-09 review: `@Version` conflicts would return 500; first increment with concurrent state changes |
| 2026-12-24 | INC-14 | Open-appointment guard takes its status set from the state machine instead of hard-coding CLOSED and CANCELLED; history endpoint gets a sort-400 test | Keep status rules only in the state machine (INC-10 source-scan test); INC-10a mechanism |
| 2026-12-24 | INC-15 | Sort and page-size work moved to INC-10a (criterion replaced by a re-run check); test-hygiene item extended to appointment, audit and later tests (unique dates, no global counts) plus a reverse-order run | INC-10a decision; INC-09 tests use the year 2091 and shared database |
| 2026-12-24 | INC-12 | Derived `getTotal()` and `getBalance()` (scale 2, `compareTo`, balance equals total until INC-13); real READY to PAID 409 test with a line item; forced appointment version increment on line-item add and remove; exact audit text `total=<amount>, balance=<amount>` with `entityType` `APPOINTMENT` via one shared formatter; audit atomicity test; check order for the write endpoints; stronger status scan (`case <STATUS>` labels and status names in string and JPQL literals) with self-test | INC-11 left a placeholder balance feeding the PAID guard; INC-10 and INC-11 reviews: `StatusAuthorityTest` cannot see `case` labels or status strings; child rows in `mappedBy` collections do not bump `@Version`; INC-11 audit text format |
| 2026-12-24 | INC-13 | Payment audit uses the INC-12 text format; payments list is not paginated; balance adds the payments term (may go negative after rollback plus removal, rejects further payments); the Mockito-spy PAID test from INC-11 must be deleted or rewritten with real data (none left alongside); registration uses the INC-12 force-increment lookup with a deterministic 409 test and an audit atomicity test | INC-11 orchestrator note on the stubbed balance test; Assumption 10 (payments survive rollbacks); concurrency of payments needs a version bump on the parent |
| 2026-12-24 | INC-14 | History must call `SortProperties.validate` with its own allow-list (400 for `bogus` and `owner.password`, size cap, VET included); open-appointment query parameter named `openStatuses`, covered by the stronger status scan | INC-10a decisions (allow-list per service, size cap through `WebConfig` customizer); INC-10 review Medium finding |
| 2026-12-24 | INC-15 | Sweep re-checks every `Pageable` endpoint for `SortProperties.validate` and extends `PagingAndSortingHardeningTest` with later lists; hygiene item states the 100-row page cap | INC-10a: the cap makes shared-database list assertions fragile |
| 2026-12-24 | INC-15, INC-16 | Split. INC-15 keeps end-to-end flows, sweeps, probe decision, paging re-check and test hygiene; new INC-16 takes login timing, prod-default validator, last-admin guard and the final gate (clean verify, `-Pcoverage`, reverse-order run, manual start). Status of INC-15 stays pending, INC-16 is new and pending | One increment held ~12 items, mixing test-only work with production changes; the split lets one agent finish each and puts the final gate after all changes |
| 2026-12-24 | INC-15 | Authorization sweep now explicit: table of every endpoint (including transitions, line items, prescriptions, payments, history, audit logs, search, clinical notes, owner pets) with a completeness test over `RequestMappingHandlerMapping` and a self-test; rows send valid bodies because validation 400 precedes method security; VET isolation sweep asserts status, version and audit count unchanged | Endpoints added after the plan was written (INC-11 to INC-14); a hand-written list would drift |
| 2026-12-24 | INC-15 | End-to-end flows specified: main story (login, owner, pet, book, check-in, notes, line items, prescription, ON_HOLD, READY, payments, PAID, CLOSED, owner delete, history, search, audit trail) plus cancellation and rollback flows; audit consistency folded into flow 1 with expected rows derived from the actions performed; "no password field in any response" helper | TASK.md section 6 flows and Acceptance 8, 9 |
| 2026-12-24 | INC-15 | Probe controllers kept (decision fixed in the plan, recorded in PROGRESS) with a test that no main mapping starts with `/test-`; exposure checks for H2 console, actuator env and 500 bodies | Both probes still used by `GlobalExceptionHandlerTest` and `SecurityIntegrationTest` |
| 2026-12-24 | INC-15 | Added two small tests: Hibernate-statistics N+1 guard for appointment list and pet history (12 rows equal to 3 rows in statement count), and a prescription optimistic-lock 409 race test reusing the INC-13 hook technique | INC-12 and INC-13 Low review notes: no automated N+1 guard, prescriptions have no concurrency test |
| 2026-12-24 | INC-15 | Dropped: README (not in TASK.md) | Avoid bloat |
| 2026-12-24 | INC-16 | Dropped the `@AssertTrue` field-name polish (cosmetic, needs a custom class-level constraint); recorded under Gaps and notes | Not worth the code and the INC-03 test change |
| 2026-12-24 | Gaps and notes | Owner soft-delete versus appointment-creation race recorded as a known limitation instead of a lock fix; also recorded: audit-log `sort` has no visible effect, payment date in UTC, `isReferenced` primitive boolean, `OwnerService` needs a mock `OpenAppointmentChecker` for slice tests, cosmetic long lines, no README | INC-14 review Medium: fix needs a cross-package owner lock plus a thread-based test for a rare admin-only race, TASK.md requires no concurrency protection here; other items are Low and cosmetic |
