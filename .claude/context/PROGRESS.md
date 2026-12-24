# Implementation Progress

One entry per increment, appended by the implementation agent; orchestrator notes are appended after each commit.

## INC-01: Foundations - error handling, configuration, health
- Result: completed
- Files changed:
  - src/main/resources/application.properties
  - src/main/java/com/tomas/vetclinic/common/ErrorDetail.java, ErrorResponse.java, ApiException.java, NotFoundException.java, ConflictException.java, BusinessRuleException.java, GlobalExceptionHandler.java, BaseEntity.java
  - src/test/java/com/tomas/vetclinic/common/ErrorProbeController.java, GlobalExceptionHandlerTest.java, HealthEndpointTest.java, BaseEntityTest.java
- Tests run:
  - `./mvnw test -Dtest='GlobalExceptionHandlerTest,HealthEndpointTest,BaseEntityTest'`: 16 tests, 0 failures
  - `./mvnw verify`: 17 tests, 0 failures, BUILD SUCCESS
- Completion criteria:
  - [x] GET /actuator/health returns 200 with {"status":"UP"} (evidence: HealthEndpointTest.returns200WithStatusUpOnHealthEndpoint)
  - [x] Invalid body gives 400 with populated details and message (evidence: GlobalExceptionHandlerTest.returns400WithDetailsWhenBodyIsInvalid)
  - [x] NotFoundException gives 404 (evidence: GlobalExceptionHandlerTest.returns404WhenNotFoundExceptionIsThrown)
  - [x] ConflictException gives 409 (evidence: GlobalExceptionHandlerTest.returns409WhenConflictExceptionIsThrown)
  - [x] Malformed JSON body gives 400 (evidence: GlobalExceptionHandlerTest.returns400WhenJsonBodyIsMalformed)
  - [x] All error tests assert the Assumption 4 JSON shape (evidence: assertErrorShape helper in GlobalExceptionHandlerTest)
  - [x] ./mvnw verify passes (evidence: 17 tests, 0 failures)
- Decisions:
  - Boot 4.2 uses Jackson 3, so the date property is `spring.jackson.datatype.datetime.write-dates-as-timestamps=false` (the `spring.jackson.serialization.*` form fails context startup).
  - `ErrorResponse.timestamp` is an `Instant` (ISO string in JSON); `details` is always an array (empty when none). Added `ErrorDetail(field, message)` record.
  - `BusinessRuleException` extends `ConflictException`; `ApiException` is abstract and carries the HttpStatus.
  - The handler also maps `HandlerMethodValidationException` (Spring 6.1+/7 raises this for constraints on `@RequestParam`/`@PathVariable`, not `ConstraintViolationException`), `MissingServletRequestParameterException` (400), and any other Spring 4xx `ErrorResponse` exception (404 for unknown URLs, 405, 415) so the catch-all does not turn them into 500. The Allow header of a 405 is not preserved.
  - The 409 for `DataIntegrityViolationException` uses a generic message and logs the cause, so no database details leak. The 500 body has a generic message and no stack trace.
  - `BaseEntity` uses `GenerationType.IDENTITY` and sets `createdAt` (Instant) in `@PrePersist`, so JPA auditing is not enabled (not needed). Updated-by/at auditing belongs to the audit increment.
  - `spring.h2.console.enabled=false` set explicitly. H2 URL is `jdbc:h2:mem:vetclinic;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE`.
  - The test-only `ErrorProbeController` lives in `src/test/.../common` under `/test-errors` and is picked up by component scanning of the app package; it is not in the production jar.
  - MockMvc test imports use Boot 4 packages (`org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc`).
- Blockers: none

Orchestrator: INC-01 committed after 1 attempt(s); review Medium findings: none

## INC-02: Security, JWT authentication and Employee entity
- Result: completed
- Files changed:
  - pom.xml (added spring-boot-starter-security, spring-boot-starter-oauth2-resource-server, spring-boot-starter-security-test)
  - src/main/resources/application.properties (app.jwt.*, app.bootstrap.admin.*)
  - src/main/java/com/tomas/vetclinic/employee/Role.java, Employee.java, EmployeeRepository.java
  - src/main/java/com/tomas/vetclinic/common/UnauthorizedException.java, GlobalExceptionHandler.java (AccessDeniedException -> 403, AuthenticationException -> 401)
  - src/main/java/com/tomas/vetclinic/security/SecurityConfig.java, JwtProperties.java, BootstrapProperties.java, JwtService.java, JsonErrorWriter.java, JsonAuthenticationEntryPoint.java, JsonAccessDeniedHandler.java, CurrentUser.java, LoginRequest.java, LoginResponse.java, AuthService.java, AuthController.java, DefaultAdminSeeder.java
  - src/test/java/com/tomas/vetclinic/security/TestUsers.java, SecurityProbeController.java, SecurityIntegrationTest.java
  - src/test/java/com/tomas/vetclinic/common/GlobalExceptionHandlerTest.java, HealthEndpointTest.java (now send an ADMIN bearer token, assertions unchanged)
- Tests run:
  - `./mvnw test -Dtest='SecurityIntegrationTest,GlobalExceptionHandlerTest,HealthEndpointTest'`: 32 tests, 0 failures
  - `./mvnw verify`: 34 tests, 0 failures, BUILD SUCCESS
- Completion criteria:
  - [x] Login with valid credentials returns 200 and a token; wrong password 401; inactive employee 401 (evidence: SecurityIntegrationTest.returns200WithTokenWhenCredentialsAreValid, returns401WhenPasswordIsWrong, returns401WhenEmployeeIsInactive)
  - [x] No token on a protected path returns 401 with the JSON error body (evidence: returns401WithJsonErrorBodyWhenNoTokenIsSent)
  - [x] VET on the ADMIN-only endpoint returns 403 with JSON body; ADMIN gets 200 (evidence: returns403WithJsonErrorBodyWhenVetCallsAdminOnlyEndpoint, returns200WhenAdminCallsAdminOnlyEndpoint)
  - [x] Expired or tampered token returns 401 (evidence: returns401WhenTokenIsExpired, returns401WhenTokenIsTampered, returns401WhenRoleInPayloadIsChangedWithoutResigning)
  - [x] /actuator/health reachable without a token (evidence: keepsHealthEndpointPublic, HealthEndpointTest)
  - [x] Stored password hash is BCrypt, not the plain password (evidence: storesPasswordsAsBcryptHashes, seedsDefaultAdminWhoCanLogIn)
  - [x] ./mvnw verify passes (evidence: 34 tests, 0 failures)
- Decisions:
  - JWT library: Spring Security OAuth2 resource server with Nimbus (`spring-boot-starter-oauth2-resource-server`), HS256, versions managed by the Boot parent. Tokens carry `sub` (username), `employeeId`, `role` (ADMIN or VET, mapped to `ROLE_` authorities) and `iat`/`exp`. Decoder uses zero clock skew.
  - `JwtProperties` validates the secret is at least 32 bytes and expiry positive at startup. Dev defaults: `app.jwt.secret` (dev-only value), `app.jwt.expiration-minutes=60`.
  - Tests do not override the JWT secret: a test-resources `application.properties` would shadow the main one, and existing tests use no profile. The dev default is used. Expired tokens are produced by the package-private `JwtService.issue(employee, issuedAt, validity)` from the test helper.
  - `GlobalExceptionHandler` now maps `AccessDeniedException` (including `@PreAuthorize` denials thrown inside controllers) to 403 and `AuthenticationException` to 401; otherwise the catch-all would return 500. Filter-level 401/403 use `JsonErrorWriter` with `ErrorResponse`.
  - Login failures (unknown user, wrong password, inactive) all return the same 401 message "Invalid username or password" via new `common.UnauthorizedException`. Blank username or password returns 400.
  - `Employee` lives in package `employee` (table `employees`), `Role` enum there; `CurrentUser` (security package) exposes `id()`, `username()`, `role()`, `isAdmin()` from the JWT principal.
  - `DefaultAdminSeeder` (ApplicationRunner) seeds admin only when the employees table is empty; credentials from `app.bootstrap.admin.*` (dev default admin / admin123).
  - `TestUsers` (test, `@Component`, public) creates employees with unique usernames (password `TestUsers.PASSWORD`) and returns `Bearer ...` strings: `adminBearer()`, `vetBearer()`, `bearer(employee)`, `expiredBearer(employee)`. Test-only `SecurityProbeController` under `/test-security/**`.
  - Existing INC-01 tests were adapted only by sending an ADMIN bearer header; `/actuator/env` still returns 404 for an authenticated caller.
- Blockers: none

Orchestrator: INC-02 committed after 1 attempt(s); review Medium findings: login timing side channel (BCrypt skipped for unknown/inactive user, AuthService); committed dev JWT secret and admin password defaults (consider failing startup outside dev/test in INC-15)

## INC-03: Employee CRUD
- Result: completed
- Files changed:
  - src/main/java/com/tomas/vetclinic/employee/EmployeeController.java, EmployeeService.java, EmployeeResponse.java, CreateEmployeeRequest.java, UpdateEmployeeRequest.java, SpecializationRule.java (new)
  - src/main/java/com/tomas/vetclinic/employee/EmployeeRepository.java (added `existsByUsernameAndIdNot`, filtered `search` query)
  - src/test/java/com/tomas/vetclinic/employee/EmployeeControllerTest.java (new)
- Tests run:
  - `./mvnw test -Dtest=EmployeeControllerTest`: 19 tests, 0 failures
  - `./mvnw verify`: 53 tests, 0 failures, BUILD SUCCESS
- Completion criteria:
  - [x] An ADMIN creates a VET and the new VET can log in (evidence: EmployeeControllerTest.adminCreatesVetWhoCanThenLogIn)
  - [x] Blank fullName returns 400 with a `details` entry for that field; duplicate username returns 409 mentioning the username (evidence: returns400WithFieldDetailWhenFullNameIsBlank, returns409MentioningUsernameWhenUsernameAlreadyExists)
  - [x] VET token on any `/api/employees` endpoint returns 403, no token returns 401 (evidence: returns403OnEveryEmployeeEndpointForVetToken, returns401OnEveryEmployeeEndpointWithoutToken)
  - [x] After DELETE the employee has `active=false`, login returns 401, GET still returns the record (evidence: deleteDeactivatesEmployeeWhoCanNoLongerLogInButRemainsReadable)
  - [x] Response JSON contains no `passwordHash` or `password` (evidence: responsesNeverContainPasswordFields; also persistedPasswordIsHashedNotPlain)
  - [x] ./mvnw verify passes (evidence: 53 tests, 0 failures)
- Decisions:
  - Self-deactivation guard throws `BusinessRuleException` (409) and is applied to DELETE and to PUT with `active=false`. `UpdateEmployeeRequest` has an optional `active` Boolean (null keeps current) so an inactive employee can be reactivated; this goes slightly beyond the listed scope, and no other endpoint reactivates.
  - "Specialization only for VET" is a `@AssertTrue` on both request records (shared `SpecializationRule`), so a violation returns 400 with `details[].field = "specializationAllowed"`. Blank specialization is stored as null.
  - Password max length 72 (BCrypt input limit) and fullName/specialization max 255 were added as validation bounds.
  - DELETE returns 200 with the deactivated employee body, not 204.
  - Authorization via class-level `@PreAuthorize("hasRole('ADMIN')")` on the controller; the list is sorted by id by default (`@PageableDefault(size = 20, sort = "id")`) and filters use one JPQL query with nullable parameters.
  - Spring Data logs a WARN that serializing `PageImpl` as-is has no stable JSON guarantee. The shape (`content`, `totalElements`, ...) follows Assumption 6; a later increment may switch to `VIA_DTO` page serialization for all lists if wanted.
- Blockers: none

Orchestrator: INC-03 committed after 1 attempt(s); review Medium findings: (1) PUT lets an ADMIN change their own role or username, so the system could end up with no active ADMIN (candidate for INC-15 hardening); (2) raw `Page<...>` list serialization logs a Spring Data WARN, decide the page serialization approach once before INC-04

## INC-04: Owner CRUD with soft delete
- Result: completed
- Files changed:
  - src/main/java/com/tomas/vetclinic/common/WebConfig.java (new, `@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)`)
  - src/main/java/com/tomas/vetclinic/owner/Owner.java, OwnerRepository.java, OwnerRequest.java, OwnerResponse.java, OwnerService.java, OwnerController.java (new)
  - src/test/java/com/tomas/vetclinic/owner/OwnerControllerTest.java, OwnerRepositoryTest.java (new)
  - src/test/java/com/tomas/vetclinic/employee/EmployeeControllerTest.java (list assertions moved to `page.*` shape, new shape/WARN test)
- Tests run:
  - `./mvnw test -Dtest=OwnerControllerTest,OwnerRepositoryTest,EmployeeControllerTest`: 39 tests, 0 failures
  - `./mvnw verify`: 73 tests, 0 failures, BUILD SUCCESS
- Completion criteria:
  - [x] `GET /api/employees` and `GET /api/owners` return `content` and `page.totalElements/totalPages/size/number`, and no PageImpl WARN is logged (evidence: EmployeeControllerTest.listUsesStablePageJsonShapeWithoutSpringDataWarning, OwnerControllerTest.listUsesStablePageJsonShapeWithoutSpringDataWarning, which also assert the old top-level `totalElements` is absent and that captured output has no "PageImpl")
  - [x] Blank name returns 400, existing phone returns 409 naming the phone (evidence: returns400WhenFullNameIsBlank, returns409NamingThePhoneWhenPhoneAlreadyExists, returns409WhenPhoneBelongsToSoftDeletedOwner)
  - [x] DELETE returns 200 with owner body, deleted owner absent from list and GET by id returns 404 (evidence: deleteReturns200WithDeletedOwnerAndHidesItFromGetAndList, returns404WhenDeletingOrUpdatingAnAlreadyDeletedOwner)
  - [x] VET can GET but gets 403 on POST, PUT, DELETE (evidence: vetCanReadButGets403OnPostPutAndDelete)
  - [x] Unique and index constraints on phone exist (evidence: OwnerRepositoryTest.savingTwoOwnersWithTheSamePhoneViolatesTheUniqueConstraint, ownersTableHasAnExplicitIndexOnPhone via H2 information_schema)
  - [x] ./mvnw verify passes (evidence: 73 tests, 0 failures)
- Decisions:
  - Page serialization: `WebConfig` in `common`; controllers keep returning `Page<Dto>`. Later list increments need no extra work.
  - Authorization is per method (`hasRole('ADMIN')` for writes, `hasAnyRole('ADMIN','VET')` for reads) since reads are shared.
  - Phone pattern: `^\+?[0-9][0-9 ()\-]{5,19}$` (6 to 20 characters, optional leading plus, digits, spaces, parentheses, hyphens). Phone is stored trimmed and compared exactly (no digit-only normalization). Blank email is stored as null.
  - Repository: `existsByPhone` (counts soft-deleted), `existsByPhoneAndIdNot`, `findByIdAndDeletedFalse`, `findByDeletedFalse`. `OwnerService.get` returns only active owners, so GET, PUT and DELETE of a deleted owner all return 404. `OwnerService.softDelete` is the hook for the rule-9 guard in INC-14.
  - `OwnerResponse` includes `deleted` and `deletedAt` so the DELETE body shows the deactivated state.
  - Default list sort is by id, matching employees.
- Blockers: none

Orchestrator: INC-04 committed after 1 attempt(s); review Medium findings: none

## INC-05: Pet CRUD with soft delete
- Result: completed
- Files changed: src/main/java/com/tomas/vetclinic/pet/{Species,Sex,Pet,PetRequest,PetResponse,PetRepository,PetService,PetController}.java; src/test/java/com/tomas/vetclinic/pet/{PetControllerTest,PetRepositoryTest}.java; .claude/context/PLAN.md (Status line); .claude/context/PROGRESS.md
- Tests run: `./mvnw test -Dtest='PetControllerTest,PetRepositoryTest'`: 21 tests, 0 failures. `./mvnw verify`: 94 tests, 0 failures, BUILD SUCCESS.
- Completion criteria:
  - [x] Blank name returns 400, duplicate chip returns 409, two pets with null chip accepted (evidence: PetControllerTest.returns400WhenNameIsBlank, returns409NamingTheChipWhenChipNumberAlreadyExists, returns409WhenChipBelongsToSoftDeletedPet, acceptsTwoPetsWithNullChipNumber)
  - [x] DELETE returns 200 with pet body, deleted pet absent from list and GET returns 404 (evidence: deleteReturns200WithPetBodyAndHidesItFromGetAndList, returns404WhenDeletingOrUpdatingAnAlreadyDeletedPet)
  - [x] Pets of a soft-deleted owner are not listed (evidence: listHidesPetsOfSoftDeletedOwnerWithoutFlaggingThePets, listByOwnerEndpointReturns404ForMissingOrSoftDeletedOwner)
  - [x] VET gets 403 on POST, PUT, DELETE (evidence: vetCanReadButGets403OnPostPutAndDelete)
  - [x] Indexes on pet.name and pet.chip_number exist (evidence: PetRepositoryTest.petsTableHasIndexesOnNameAndChipNumber via H2 information_schema.index_columns)
  - [x] ./mvnw verify passes (evidence: 94 tests, 0 failures)
- Decisions:
  - Table `pets`, explicit indexes `idx_pets_name` and `idx_pets_chip_number`; unique constraint on `chip_number` (nullable, so H2 accepts several nulls). Blank chip is normalized to null, as are blank breed and color.
  - Enums `Species` (DOG, CAT, OTHER) and `Sex` (MALE, FEMALE, UNKNOWN) stored as strings. Species is required; sex is optional and defaults to UNKNOWN. Weight is `BigDecimal` (precision 7, scale 2, `@Positive`, `@Digits(5,2)`), dateOfBirth `@PastOrPresent`.
  - Owner lookup goes through `OwnerService.get` (active owner or 404); the pet package imports only `Owner` and `OwnerService`.
  - Repository: `existsByChipNumber` (counts soft-deleted), `existsByChipNumberAndIdNot`, `findByIdAndDeletedFalse`, and derived listings `findByDeletedFalseAndOwnerDeletedFalse` and `findByOwnerIdAndDeletedFalseAndOwnerDeletedFalse`, so pets of a soft-deleted owner are hidden without flagging the pets.
  - `GET /api/pets/{id}`, PUT and DELETE only look at the pet's own `deleted` flag (pets of a deleted owner stay reachable by id; only listings hide them, as scoped). `GET /api/owners/{ownerId}/pets` returns 404 for a missing or deleted owner; `GET /api/pets?ownerId=` just filters (empty result for a deleted owner).
  - `PetResponse` exposes `ownerId` (not the owner entity) plus `deleted` and `deletedAt`. The owner is lazy; owner is not changeable on update. Default list sort by id.
- Blockers: none

Orchestrator: INC-05 committed after 1 attempt(s); review Medium findings: client-controlled `Pageable` sort has no mapping for Spring Data `PropertyReferenceException` (an unknown `?sort=` property likely returns 500 instead of 400; applies to all list endpoints, candidate for INC-15 hardening)

## INC-06: Service and Medication price lists CRUD
- Result: completed
- Files changed: src/main/java/com/tomas/vetclinic/catalog/ (ServiceItem, Medication, ServiceItemRepository, MedicationRepository, ServiceItemRequest/Response, MedicationRequest/Response, ServiceItemService, MedicationService, ServiceItemController, MedicationController); src/test/java/com/tomas/vetclinic/catalog/ (ServiceItemControllerTest, MedicationControllerTest, CatalogRepositoryTest); .claude/context/PLAN.md (INC-06 status); .claude/context/PROGRESS.md
- Tests run: `./mvnw test -Dtest=ServiceItemControllerTest,MedicationControllerTest,CatalogRepositoryTest`: 26 tests, 0 failures. `./mvnw verify`: 120 tests, 0 failures, BUILD SUCCESS.
- Completion criteria:
  - [x] An ADMIN can create, read, update, list and delete both catalogs (evidence: adminCreatesServiceAndReadsItBack, updateChangesFieldsAndAllowsKeepingOwnCode, listPaginatesAndFiltersByNameIgnoringCase, adminDeletesServiceWith204AndItIsGone, and the same tests in MedicationControllerTest)
  - [x] A duplicate code or SKU returns 409; a negative price or blank name returns 400 (evidence: returns409NamingTheCodeWhenCodeAlreadyExists, returns409NamingTheSkuWhenSkuAlreadyExists, updateReturns409WhenCodeBelongsToAnotherService..., updateReturns409WhenSkuBelongsToAnotherMedication..., returns400WhenNameIsBlankOrPriceNegativeOrDurationBelowOne, returns400WhenNameBlankOrPriceNegativeOrFieldsMissing)
  - [x] A VET can read but gets 403 on writes (evidence: vetCanReadButGets403OnPostPutAndDelete in both controller tests)
  - [x] `./mvnw verify` passes (evidence: 120 tests, 0 failures)
- Decisions:
  - Package `catalog`; entities `ServiceItem` (table `services`) and `Medication` (table `medications`), explicit `@Index` on `name` for both; unique code/SKU via `@Column(unique = true)`. Money is `BigDecimal` precision 12, scale 2 with `@DecimalMin("0.00")` and `@Digits(integer = 10, fraction = 2)`; durationMinutes uses `@Min(1)`.
  - DELETE is a hard delete answered with 204 No Content. Services delete with `delete` plus `flush` inside the transaction and translate `DataIntegrityViolationException` into a `ConflictException` (409) naming the code or SKU, so the FK check works as soon as INC-12 adds referencing tables. No explicit reference check was added (INC-12). The 409 path is tested with a temporary FK table created through `JdbcTemplate` and dropped in a `finally`.
  - `name` filter is optional, case-insensitive contains (`findByNameContainingIgnoreCase`); a blank filter means no filter. Code, SKU, name and dosageForm are trimmed. Default sort by id, default size 20. Medication `dosageForm` is a required free-text string (max 100), not an enum, since TASK.md does not fix the values.
  - Existing unrelated `?sort=bogus` handling is left for INC-15, as noted in the INC-05 review.
- Blockers: none

Orchestrator: INC-06 committed after 1 attempt(s); review Medium findings: none

## INC-07: Search endpoint
- Result: completed
- Files changed: src/main/java/com/tomas/vetclinic/common/BadRequestException.java (new), src/main/java/com/tomas/vetclinic/owner/OwnerRepository.java (search query), src/main/java/com/tomas/vetclinic/pet/PetRepository.java (search query, owners' pets finder), src/main/java/com/tomas/vetclinic/search/{SearchController,SearchService,SearchResponse,PetMatch,OwnerMatch,PetSummary,OwnerSummary}.java (new), src/test/java/com/tomas/vetclinic/search/SearchControllerTest.java (new)
- Tests run: `./mvnw test -Dtest=SearchControllerTest`: 12 tests, 0 failures; `./mvnw verify`: 132 tests, 0 failures
- Completion criteria:
  - [x] Search by an exact phone returns that owner and their pets (evidence: SearchControllerTest.exactPhoneReturnsTheOwnerAndTheirPets)
  - [x] Search by an exact chip number returns that pet (evidence: exactChipReturnsThatPetWithItsOwner, partialChipDoesNotMatch)
  - [x] Search by a partial, case-insensitive owner name and pet name returns the matches (evidence: partialCaseInsensitiveOwnerNameMatches, partialCaseInsensitivePetNameMatches, combinedParametersNarrowTheResult)
  - [x] A soft-deleted owner and a soft-deleted pet never appear in any search (evidence: softDeletedOwnerAndTheirPetsNeverAppear, softDeletedPetNeverAppearsButOwnerAndOtherPetsDo)
  - [x] No token returns 401, and no query returns 400 (evidence: returns401WithoutToken, returns400WhenNoQueryIsGiven, returns400WhenAllParametersAreBlank)
  - [x] `./mvnw verify` passes (evidence: 132 tests, 0 failures)
- Decisions:
  - Design: `GET /api/search?q&ownerName&phone&petName&chip`, ADMIN and VET. Blank values count as absent; if all five are absent or blank the service throws a new `common.BadRequestException` (400, shared error JSON). When several parameters are given they must all match (AND). `q` is an OR across owner name, owner phone, pet name (contains, case-insensitive) and chip (exact, case-sensitive, trimmed). Individual params: `ownerName` and `phone` and `petName` are contains, `chip` is exact.
  - Response `{ "pets": [ { "pet": PetSummary, "owner": OwnerSummary } ], "owners": [ { "owner": OwnerSummary, "pets": [PetSummary] } ] }`. Pets list: active pets of active owners matching on their own fields or their owner's fields (so a phone search returns the owner's pets). Owners list: active owners matching on owner fields or having an active pet matching the pet criteria; the owner's `pets` are all of their active pets, loaded with one extra query. The pets query uses join fetch on the owner and the whole service runs in `@Transactional(readOnly = true)`.
  - Queries are JPQL `@Query` methods added to `OwnerRepository.search` and `PetRepository.search` (no native SQL). Absent criteria are passed as empty strings (never null) to avoid null-typed bind parameters. LIKE patterns are lower-cased and have `\`, `%`, `_` escaped with `escape '\'`. Contains matches cannot use the name and phone indexes; chip equality uses the chip index.
  - Each list is capped at 50 results (`SearchService.MAX_RESULTS`), ordered by name then id, with no pagination or truncation flag. Documented in the service Javadoc.
  - Added `BadRequestException` to `common` since no 400 ApiException existed.
- Blockers: none

Orchestrator: INC-07 committed after 1 attempt(s); review Medium findings: (1) each result list is silently capped at 50 with no truncation flag or pagination (Assumption 6 says lists are paginated; candidate for a `truncated` flag in INC-15); (2) `owners[].pets` is the owner's full active pet list, a different shape from the top-level `pets` list, worth documenting; (3) contains matches on lower(...) cannot use the name or phone indexes (known limit, no action)

## INC-08: Audit log infrastructure and read endpoint
- Result: completed
- Files changed: src/main/java/com/tomas/vetclinic/common/ClockConfig.java (new), src/main/java/com/tomas/vetclinic/audit/{AuditAction,AuditLog,AuditLogRepository,AuditService,AuditLogResponse,AuditLogController}.java (new), src/test/java/com/tomas/vetclinic/security/TestUsers.java (added `runAs`), src/test/java/com/tomas/vetclinic/audit/{AuditServiceTest,AuditLogControllerTest}.java (new)
- Tests run: `./mvnw test -Dtest=AuditServiceTest,AuditLogControllerTest`: 13 tests, 0 failures; `./mvnw verify`: 145 tests, 0 failures
- Completion criteria:
  - [x] `AuditService.record` inside a transaction as a given user persists one row with the correct employee and a non-null timestamp (evidence: AuditServiceTest.recordPersistsOneRowWithTheActingEmployeeAndATimestamp)
  - [x] If the surrounding transaction rolls back, no audit row remains (evidence: AuditServiceTest.recordLeavesNoRowWhenTheSurroundingTransactionRollsBack; also recordRefusesToRunOutsideATransaction)
  - [x] ADMIN queries `GET /api/audit-logs?entityType=...&entityId=...` and sees only matching rows; VET gets 403; no token gets 401 (evidence: AuditLogControllerTest.adminSeesOnlyRowsMatchingEntityTypeAndEntityId, returns403ForVet, returns401WithoutToken)
  - [x] `./mvnw verify` passes (evidence: 145 tests, 0 failures)
- Decisions:
  - `Clock` bean (`Clock.systemUTC()`) lives in `common.ClockConfig`; INC-13 reuses it.
  - `AuditAction` is an enum (STATUS_CHANGE, STATUS_ROLLBACK, LINE_ITEM_ADDED, LINE_ITEM_REMOVED, PAYMENT_REGISTERED), stored as string. `entityType` is a free string (for example "APPOINTMENT"). Later increments call `auditService.record(String entityType, Long entityId, AuditAction action, String oldValue, String newValue)`.
  - `AuditLog` is standalone (not a `BaseEntity`), annotated `@Immutable`, all columns `updatable = false`, no setters. `AuditLogRepository` extends plain `Repository` (only `save` and `search`), so no update or delete is exposed. Table `audit_logs`, index `idx_audit_logs_entity (entity_type, entity_id)`. Actor stored as `employeeId` and `employeeUsername` snapshot columns (no FK). `oldValue` and `newValue` are up to 2000 chars.
  - `record` is `@Transactional(propagation = MANDATORY)`: calling it without an active transaction throws `IllegalTransactionStateException`, so callers must be transactional services.
  - `GET /api/audit-logs` (class-level `hasRole('ADMIN')`): filters `entityType`, `entityId`, `action`, `employeeId`, `from`, `to` (`Instant`, ISO-8601; inclusive bounds). Default page size 20, ordered `timestamp desc, id desc` in the JPQL (a client `sort` param would only be appended as a tie-breaker). Invalid `from`, `action` or `entityId` gives 400 via the type-mismatch handler; `from` after `to` gives 400 via `BadRequestException`. Nullable-parameter JPQL works on H2 including `Instant` and enum parameters.
  - Test helper: `TestUsers.runAs(Employee, Supplier<T>)` sets a `JwtAuthenticationToken` with `sub`, `employeeId`, `role` claims and restores the previous context afterwards (a single Supplier overload to avoid lambda ambiguity; return null for void blocks).
- Blockers: none

Orchestrator: INC-08 committed after 1 attempt(s); review Medium findings: (1) `GET /api/audit-logs?sort=bogus` likely returns 500 (the sort-handling gap already queued for INC-15; include this endpoint in that sweep); (2) append-only is enforced only at Java level (@Immutable, plain Repository, no setters), not by the database, which is acceptable for scope

## INC-09: Appointment entity - create, read, list
- Result: completed
- Files changed:
  - src/main/java/com/tomas/vetclinic/appointment/Appointment.java, AppointmentStatus.java, AppointmentRepository.java, AppointmentService.java, AppointmentController.java, AppointmentResponse.java, CreateAppointmentRequest.java, ClinicalNotesRequest.java
  - src/main/java/com/tomas/vetclinic/pet/PetService.java (added `getIncludingDeleted`)
  - src/test/java/com/tomas/vetclinic/appointment/AppointmentControllerTest.java
  - .claude/context/PLAN.md (INC-09 status), .claude/context/PROGRESS.md
- Tests run:
  - `./mvnw test -Dtest=AppointmentControllerTest`: 31 tests, 0 failures
  - `./mvnw verify -Pcoverage`: 176 tests, 0 failures, coverage gate met, BUILD SUCCESS
- Completion criteria:
  - [x] ADMIN creates an appointment: BOOKED, pet, vet, responsible admin id, total 0, balance 0 (evidence: adminCreatesBookedAppointmentWithPetVetAndResponsibleAdmin)
  - [x] VET token on POST returns 403 (evidence: returns403WhenVetCreatesAppointment)
  - [x] Vet A gets 403 on vet B's appointment and 200 on own; vet list never contains other vet's rows, `vetId=B` gives an empty page (evidence: vetGets403OnAnotherVetsAppointmentAnd200OnOwn, vetListNeverContainsAnotherVetsAppointments)
  - [x] List filters by date range, vet, pet, status, one test each (evidence: listFiltersByDateRange, listFiltersByVet, listFiltersByPet, listFiltersByStatus)
  - [x] Soft-deleted pet 409, active pet with soft-deleted owner 409, unknown pet 404, missing fields 400 (evidence: returns409WhenPetIsSoftDeleted, returns409WhenOwnerOfActivePetIsSoftDeleted, returns404WhenPetDoesNotExist, returns400WhenRequiredFieldsAreMissing)
  - [x] GET by id returns 200 with populated pet and owner summaries after pet, and separately owner, is soft-deleted in the database (evidence: readReturnsPetAndOwnerSummariesAfterPetIsSoftDeleted, readReturnsPetAndOwnerSummariesAfterOwnerIsSoftDeleted)
  - [x] ./mvnw verify passes (evidence: 176 tests, 0 failures)
- Decisions:
  - Empty collections for line items, prescriptions and payments are not declared (the entities do not exist yet); INC-12/13 add them. `getTotal()` and `getBalance()` return `new BigDecimal("0.00")`.
  - Vet validation: unknown vet id gives 404 (via `EmployeeService.get`), an employee that is not a VET or is inactive gives 400 (`BadRequestException`). Pet checks run before vet checks.
  - `AppointmentService` methods return `AppointmentResponse` (built inside the transaction) so the lazy pet owner is readable for soft-deleted pets/owners. The response has nested `pet{id,name,species,deleted}`, `owner{id,fullName,phone,deleted}`, `vet{id,fullName}`, `responsibleAdminId`, `total`, `balance`, `version`. The appointment package imports only `Pet`/`PetService` from the pet feature (the owner is reached through `pet.getOwner()` without importing `Owner`).
  - Per-vet 403 is raised in the service as Spring `AccessDeniedException` (already mapped to 403 JSON by `GlobalExceptionHandler`). Clinical-notes PATCH is `@PreAuthorize("hasRole('VET')")` plus an assigned-vet check; check order is 404, 403, then 409 for the status.
  - Clinical notes PATCH is partial: null fields stay unchanged, a blank string clears the field, a body with all three null gives 400. Text columns are 4000 chars with `@Size(max=4000)`.
  - Temporary `NOTES_EDITABLE` EnumSet in `AppointmentService` (CHECKED_IN, IN_PROGRESS, ON_HOLD) is to be replaced by the state machine's `isEditable` in INC-10. `Appointment.setStatus` and `setCancellationReason` are package-private (tests in the same package use them; INC-11 services in the package will too).
  - List uses one JPQL query with optional null-able filters and an `@EntityGraph` for pet, owner, vet and admin; date range is inclusive on both ends; default sort is dateTime desc, then id asc (`@SortDefault`). An invalid `status` value gives 400 through the existing type-mismatch handler.
  - `PetService.getIncludingDeleted(id)` added (404 only when no row exists).
- Blockers: none

Orchestrator: INC-09 committed after 1 attempt(s); review Medium findings: (1) the clinical-notes "empty body gives 400" check runs before the 404 and 403 checks, so an unassigned VET or a missing appointment gets 400 (no leak, but inconsistent with `get`); (2) `ObjectOptimisticLockingFailureException` (from `@Version`) has no mapping in GlobalExceptionHandler and would return 500 instead of 409, INC-11/INC-12 must add the 409 mapping; (3) client-controlled `?sort=` on the appointment list has the same unknown-property gap as owners, pets and audit logs (INC-15 sweep)

## INC-10: Appointment state machine component with unit tests
- Result: completed
- Files changed:
  - src/main/java/com/tomas/vetclinic/appointment/statemachine/AppointmentStateMachine.java, Edge.java, Guard.java, Transition.java, TransitionContext.java, TransitionKind.java, InvalidTransitionException.java (all new)
  - src/main/java/com/tomas/vetclinic/appointment/AppointmentService.java (state machine injected, `NOTES_EDITABLE` deleted, clinical-notes check order fixed)
  - src/test/java/com/tomas/vetclinic/appointment/statemachine/AppointmentStateMachineTest.java, StatusAuthorityTest.java (new)
  - src/test/java/com/tomas/vetclinic/appointment/AppointmentControllerTest.java (6 new order tests)
  - .claude/context/PLAN.md (INC-10 status), .claude/context/PROGRESS.md
- Tests run:
  - `./mvnw test -Dtest='AppointmentStateMachineTest,StatusAuthorityTest,AppointmentControllerTest'`: two small test-expectation mistakes fixed on the first run (self-transition message of terminal statuses, scanner self-test not stripping comments), then green
  - `./mvnw verify`: 537 tests, 0 failures, BUILD SUCCESS (was 176; 349 in AppointmentStateMachineTest counting parameterized cases, 6 in StatusAuthorityTest, 37 in AppointmentControllerTest)
- Completion criteria:
  - [x] Parameterized test over all 8 x 8 pairs: allowed pairs succeed for the right role with a valid context, every other pair throws `InvalidTransitionException` (evidence: AppointmentStateMachineTest.acceptsAPairOnlyForTheListedRoleWithAValidContext (64 cases, both roles each), thirteenDistinctPairsAreAllowedAndTheRestAreRejected)
  - [x] Per allowed edge: wrong role, VET who is not assigned, each guard failing (deleted pet, deleted owner, missing or blank reason, blank diagnosis, balance 0.01 and -0.01 not zero) (evidence: rejectsTheOtherRoleEvenWithAValidContext, rejectsAVetWhoIsNotTheAssignedOne, rejectsAVetWhenActorOrAssignedVetIsUnknown, rejectsAMissingOrBlankReasonWhereOneIsRequired, rejectsReadyWithAMissingOrBlankDiagnosis, rejectsPaidWhenTheBalanceIsNotZero, rejectsCheckInWhenThePetIsDeleted, rejectsCheckInWhenTheOwnerIsDeleted, plus acceptance of balance 0, 0.00, 0.000, -0.00 and tests that other edges ignore guards that are not theirs)
  - [x] Rollbacks: each of the five succeeds for an ADMIN with a reason, fails without a reason and for a VET; CLOSED and CANCELLED reject every target (evidence: anAdminWithAReasonRollsBack, aRollbackWithoutAReasonIsRejected, aVetCannotRollBack, thereAreExactlyTheFiveRollbacksOfAssumption10, terminalStatusesRejectEveryTargetForEveryRole, theAssignedVetResumesAnOnHoldAppointmentAsAForwardMove, anAdminResumingAnOnHoldAppointmentIsARollbackWithAReason, anAdminResumingAnOnHoldAppointmentNeedsAReason)
  - [x] Self-transitions rejected (evidence: rejectsSelfTransitions for all 8 statuses, both roles)
  - [x] isEditable, canAcceptPayments, isTerminal for every status; openStatuses() is exactly the six non-terminal statuses (evidence: isEditableOnlyWhileCheckedInInProgressOrOnHold, canAcceptPaymentsOnlyWhileReady, isTerminalOnlyForClosedAndCancelled, openStatusesAreExactlyTheSixNonTerminalStatuses, openStatusesCannotBeModifiedByACaller)
  - [x] Clinical-notes PATCH order 404, 403, 400, 409, and existing notes tests still pass using the state machine (evidence: AppointmentControllerTest.returns404ForAnEmptyClinicalNotesBodyOnAMissingAppointment, returns403ForAnEmptyClinicalNotesBodyFromAVetWhoIsNotAssigned, returns403BeforeReportingANonEditableStatusToAVetWhoIsNotAssigned, returns400ForAnEmptyClinicalNotesBodyFromTheAssignedVetInEveryEditableStatus, returns400BeforeReportingANonEditableStatusForAnEmptyClinicalNotesBody, returns409ForAValidClinicalNotesBodyInBookedStatus; the 31 INC-09 tests all pass)
  - [x] Single authority source-scan test with allow-list; `NOTES_EDITABLE` gone (evidence: StatusAuthorityTest.noClassOutsideTheStateMachineReferencesAStatusConstantExceptTheInitialBooked, theAllowListIsNotStale, theTemporaryNotesEditableConstantNoLongerExists, theScannerIgnoresCommentsAndStringsButCatchesCodeReferences)
  - [x] ./mvnw verify passes (evidence: 537 tests, 0 failures)
- Decisions:
  - `AppointmentStateMachine` is a Spring `@Component` with no dependencies (tests use `new`). Edges are data: a static `List<Edge>` indexed into an `EnumMap` of from, to, edges. `Edge(from, to, kind, role, guards)`; `Guard` is an enum (PET_ACTIVE, OWNER_ACTIVE, REASON_PROVIDED, DIAGNOSIS_PROVIDED, ZERO_BALANCE) with a predicate and message. A VET edge always means "assigned vet only". `Transition(kind, edge)`. `edges()` is exposed for tests and documentation.
  - ON_HOLD to IN_PROGRESS has two edges: FORWARD (VET, assigned) and ROLLBACK (ADMIN, reason). `decide` picks the edge whose role equals the actor role, so an ADMIN gets the rollback and the assigned VET the forward move. The 5 rollbacks plus the 7 forward and 2 cancel edges give 14 edges and 13 distinct (from, to) pairs.
  - Check order inside `decide`: edge exists (terminal source gets "is a terminal status"), role, assigned vet, guards (in `Guard` declaration order). Messages follow "Cannot move appointment from X to Y: <rule>" and the exception extends `BusinessRuleException` (409), so `GlobalExceptionHandler` is unchanged.
  - `isTerminal` and `openStatuses()` are derived from the edge table (no outgoing edge), not from a separate constant. `openStatuses()` returns an unmodifiable set. `isEditable` (CHECKED_IN, IN_PROGRESS, ON_HOLD) and `canAcceptPayments` (READY) are small enum sets in the state machine.
  - A null actor role, null balance, or null reason is treated as "guard not satisfied", never as an NPE. Null `current`, `target` or `ctx` throws `NullPointerException` (programming error).
  - Source-scan allow-list: only `appointment/Appointment.java`, and only the constant `BOOKED` (field initializer of the new appointment). The scan strips comments, string literals, text blocks and char literals, then matches `AppointmentStatus.<UPPER_CASE>` (also fully qualified) and a static wildcard import of `AppointmentStatus`. It does not catch bare constants in a `case` label of an enum switch; reviewers should keep that in mind for INC-11 to INC-14. The same test class also checks that the statemachine package imports no repository, web, servlet, security, `CurrentUser`, `Clock` or JPA type.
  - Clinical-notes check order in `AppointmentService.updateClinicalNotes` is now: find (404), assigned VET (403), all fields null (400), `stateMachine.isEditable` (409). The controller still has `@PreAuthorize("hasRole('VET')")`, so an ADMIN gets 403 before the service. Bean Validation size errors (400) still run first.
  - `Appointment.setStatus` and `setCancellationReason` are unchanged and still have no production caller.
- Blockers: none

Orchestrator: INC-10 committed after 1 attempt(s); review Medium findings: `StatusAuthorityTest` only catches `AppointmentStatus.X` and a wildcard static import, so it cannot see a bare `case READY:` switch label or status names inside string literals (for example JPQL `status not in ('CLOSED','CANCELLED')` or `valueOf("READY")`); INC-11 to INC-14 reviews must check this by hand, and INC-14's open-appointment query must take its statuses from `openStatuses()` as a parameter

## INC-10a: Paging and sorting hardening for all list endpoints
- Result: completed
- Files changed:
  - New: `src/main/java/com/tomas/vetclinic/common/SortProperties.java`, `src/test/java/com/tomas/vetclinic/common/PagingAndSortingHardeningTest.java`
  - Main: `common/GlobalExceptionHandler.java`, `common/WebConfig.java`, `employee/EmployeeService.java`, `owner/OwnerService.java`, `pet/PetService.java`, `catalog/ServiceItemService.java`, `catalog/MedicationService.java`, `audit/AuditService.java`, `appointment/AppointmentService.java`, `src/main/resources/application.properties`
  - Tests: `common/ErrorProbeController.java`, `common/GlobalExceptionHandlerTest.java` (3 new tests), `employee/EmployeeControllerTest.java`, `pet/PetControllerTest.java`, `appointment/AppointmentControllerTest.java` (existing presence assertions made robust against the new 100 cap)
- Tests run:
  - Before the fix, `PagingAndSortingHardeningTest` showed 500 for `?sort=bogus` on all 7 lists and on `/api/owners/{id}/pets` (reproduced).
  - `./mvnw test -Dtest=PagingAndSortingHardeningTest`: 29 tests, 0 failures.
  - `./mvnw verify -Pcoverage`: 569 tests, 0 failures, coverage gate met. (First plain `verify` run failed 1 test, `EmployeeControllerTest.listFiltersByRoleAndActiveAndPaginates`, because it relied on `size=200`; fixed, see Decisions.)
- Completion criteria:
  - [x] `?sort=bogus` returns 400 in the Assumption 4 shape naming `bogus` on employees, owners, pets, services, medications, audit-logs, appointments (evidence: PagingAndSortingHardeningTest.returns400NamingTheUnknownSortPropertyOnEveryList, 7 cases, ADMIN token; also returns400NamingTheOwnerPetsUnknownSortProperty and returns400WhenSortingByASensitiveOrNestedPath for `password`, `owner.password`, `vet.password` on all 7)
  - [x] Valid sorts still return 200 (evidence: PagingAndSortingHardeningTest.returns200ForAValidSort, 9 cases including `/api/owners?sort=fullName,desc`, `/api/appointments?sort=dateTime,asc`, `/api/audit-logs?sort=id,asc`, `/api/pets?sort=name`)
  - [x] `?size=100000` gives `page.size` <= 100 on owners, appointments, audit-logs (evidence: PagingAndSortingHardeningTest.clampsAnOversizedPageSizeToTheMaximum)
  - [x] A VET calling `/api/appointments?sort=bogus` gets 400, also with another vet's `vetId` (evidence: returns400WhenAVetSortsAppointmentsByAnUnknownProperty, returns400WhenAVetSortsAppointmentsOfAnotherVetByAnUnknownProperty)
  - [x] `./mvnw verify` passes (evidence: 569 tests, 0 failures, with and without `-Pcoverage` gate)
- Decisions:
  - Mechanism: an explicit allow-list per service through `common.SortProperties.validate(Pageable, Set<String>)` (throws `BadRequestException` "Cannot sort by 'x'. Sortable properties: ..."), called first in each `list`/`search` method (before the VET restriction in `AppointmentService.list`). Used on all lists, not only the `@Query` ones, because a derived-query list would otherwise accept sorting by `password` hash on employees or `owner.password` on pets (a valid JPA path). Allow-lists sit as `SORTABLE` constants next to each service and cover the DTO-visible fields (pets also allow `owner.id`; appointments allow id, dateTime, status, createdAt; audit logs allow id, entityType, entityId, action, employeeId, employeeUsername, timestamp).
  - Backstop in `GlobalExceptionHandler`: `PropertyReferenceException` (package `org.springframework.data.core` in Spring Data 4) maps to 400 "Cannot sort by 'x'"; `InvalidDataAccessApiUsageException` is handled only to unwrap a `PropertyReferenceException` cause, any other one is delegated to `handleUnexpected` (still 500, message not leaked). Three probe tests in `GlobalExceptionHandlerTest` cover direct, wrapped and unrelated cases.
  - `spring.data.web.pageable.max-page-size=100` in `application.properties` had no effect on its own: `@EnableSpringDataWebSupport` (for VIA_DTO) makes Boot's `DataWebAutoConfiguration` back off (`@ConditionalOnMissingBean(PageableHandlerMethodArgumentResolver)`), so the property is not applied by Boot and the size stayed at Spring Data's 2000. `WebConfig` now defines a `PageableHandlerMethodArgumentResolverCustomizer` bean that reads the same property (default 100) and calls `setMaxPageSize`. Later `spring.data.web.pageable.*` properties (for example default page size) are NOT applied for the same reason.
  - The audit-log JPQL keeps its fixed `order by timestamp desc, id desc`; a client `sort` is still appended after it (unchanged behavior; `sort=id,asc` returns 200). Default sorts, response shapes and authorization are untouched.
  - Existing tests that asked for `size=200/500` and asserted presence of a just-created row (EmployeeControllerTest list filter, PetControllerTest `listHidesPetsOfSoftDeletedOwner...`, AppointmentControllerTest `adminListSeesAppointmentsOfEveryVet`) now use `sort=id,desc` with a size of at most 100, since the cap makes the newest rows fall on a later page of the shared database. INC-15 test hygiene should keep this in mind: tests must not assume a page can hold more than 100 rows.
  - No status constants referenced in new production code (StatusAuthorityTest still green).
- Blockers: none

Orchestrator: INC-10a committed after 1 attempt(s); review Medium findings: none. Process note: the implementation agent used a one-off `sed` on its own new test file (against the Write/Edit rule in CLAUDE.md); the reviewer confirmed the final file content is sound. Low notes carried to INC-15: audit-log `sort` is accepted but has no visible effect (fixed order), and the sort check is case-sensitive

## INC-11: Transition endpoint, audit and rollback wiring
- Result: completed
- Files changed:
  - main: `appointment/TransitionRequest.java` (new), `appointment/AppointmentService.java` (new `transition`, `AuditService` injected, `normalize` made null-safe), `appointment/AppointmentController.java` (new endpoint), `common/GlobalExceptionHandler.java` (optimistic-lock mapping)
  - test: `appointment/AppointmentTransitionTest.java` (new, 24 tests), `appointment/AppointmentTransitionHooksTest.java` (new, 6 tests), `common/ErrorProbeController.java` (two probe endpoints), `common/GlobalExceptionHandlerTest.java` (two tests)
  - `.claude/context/PLAN.md` (INC-11 status only)
- Tests run:
  - `./mvnw test -Dtest='AppointmentTransitionTest,AppointmentTransitionHooksTest,GlobalExceptionHandlerTest,StatusAuthorityTest'`: green after fixes (first run found a NPE in `normalize` for a null reason, and a hook that ran inside the request transaction, both fixed)
  - `./mvnw verify`: 601 tests, 0 failures, BUILD SUCCESS (baseline 569, +32)
- Completion criteria:
  - [x] Full happy path BOOKED, CHECKED_IN, IN_PROGRESS, ON_HOLD, IN_PROGRESS, READY (diagnosis set), PAID, CLOSED with the right role at each step; exactly 7 audit rows, none for creation, with the employee id on each (evidence: `AppointmentTransitionTest.walksTheWholeLifecycleWithOneAuditRowPerStepAndTheActingEmployee`)
  - [x] CANCELLED from BOOKED and from CHECKED_IN with a reason (200, stored in `cancellationReason`); 409 without a reason or with a blank one (evidence: `cancelsFromBookedWithAReasonAndStoresIt`, `cancelsFromCheckedInWithAReasonAndStoresIt`, `returns409WhenCancellingWithoutAReason`)
  - [x] VET BOOKED to CHECKED_IN is 409, ADMIN CHECKED_IN to IN_PROGRESS is 409, another VET is 403, status unchanged and no audit row in each case (evidence: `returns409WhenAVetChecksTheAppointmentIn`, `returns409WhenAnAdminStartsTheAppointment`, `returns403WhenAnotherVetStartsTheAppointment`, `returns403ForAnotherVetBeforeTheStateMachineJudgesTheTransition`)
  - [x] IN_PROGRESS to READY with empty (and blank) diagnosis is 409; BOOKED to CHECKED_IN with a soft-deleted pet is 409 (also soft-deleted owner) (evidence: `returns409WhenReadyWithAnEmptyDiagnosis`, `returns409WhenReadyWithABlankDiagnosis`, `returns409WhenCheckingInAnAppointmentOfASoftDeletedPet`, `...SoftDeletedOwner`)
  - [x] READY to PAID with a non-zero balance is 409 (evidence: `AppointmentTransitionHooksTest.returns409WhenPayingWithANonZeroBalance`; the balance is a placeholder until INC-12, so a spy on the state machine replaces the context balance with 25.50 before delegating to the real `decide`. `theServiceHandsTheCurrentSituationToTheStateMachine` captures the real context the service builds. INC-13 must add the real-data version.)
  - [x] ADMIN rollback READY to IN_PROGRESS with a reason is 200 with one `STATUS_ROLLBACK` row; without a reason 409; VET rollback 409 (assigned vet) or 403 (other vet); rollback out of CLOSED or CANCELLED 409; the other four rollback edges are audited as `STATUS_ROLLBACK`; ON_HOLD to IN_PROGRESS by the assigned VET is `STATUS_CHANGE` (evidence: `adminRollsBackReadyToInProgressWithAReasonAndAuditsItAsARollback`, `adminRollsBackEveryRollbackEdgeAsARollback`, `returns409WhenAnAdminRollsBackWithoutAReason`, `returns409WhenTheAssignedVetAttemptsARollback`, `returns403WhenAnotherVetAttemptsARollback`, `returns409WhenRollingBackOutOfClosedOrCancelled`, `theAssignedVetResumesAnOnHoldAppointmentAsAForwardChange`)
  - [x] Optimistic lock, handler: probe endpoint throwing `ObjectOptimisticLockingFailureException` returns 409 in the Assumption 4 shape with the agreed message, no entity name leaked (evidence: `GlobalExceptionHandlerTest.returns409WithTheConcurrencyMessageOnOptimisticLockFailure`, and `returns409OnAnyOptimisticLockingFailureSubclass` for the parent type)
  - [x] Optimistic lock, real entity: stale copy saved in a later transaction throws `ObjectOptimisticLockingFailureException` (evidence: `AppointmentTransitionHooksTest.staleWriteOfTheSameAppointmentFailsBecauseOfTheVersionField`)
  - [x] Optimistic lock, HTTP level, deterministic: 409 with the agreed message, status unchanged, version is the bumped one, no audit row (evidence: `AppointmentTransitionHooksTest.returns409AndKeepsTheStatusWhenAnotherChangeCommitsBetweenTheLoadAndTheFlush`). A `@MockitoSpyBean CurrentUser` bumps the `version` column in a `REQUIRES_NEW` transaction on the first `role()` call, which the service makes after loading the appointment and before the flush. A plain `JdbcTemplate` update does not work: it joins the request's transaction and is rolled back with it. A version bump committed before the request is not a conflict, because the service loads the current version (`succeedsWhenAnotherChangeCommittedBeforeTheRequest...`).
  - [x] `./mvnw verify` passes (601 tests)
- Decisions:
  - Endpoint: `POST /api/appointments/{id}/transitions`, `@PreAuthorize("hasAnyRole('ADMIN','VET')")`, body `TransitionRequest(@NotNull targetStatus, @Size(max=1000) reason)`; response is `AppointmentResponse` (200). Reason is capped at 1000 characters so audit new value (status + " (reason: ...)") always fits the 2000-char column; trimmed, blank treated as absent. A missing or unknown `targetStatus` is 400.
  - Order of checks in `AppointmentService.transition`: 404, then 403 (a VET who is not the assigned vet, for any target, before the state machine), then `decide` (409). So "409 or 403 as designed": other vet = 403; assigned VET on an ADMIN-only edge (check-in, PAID, CLOSED, cancel, any rollback) = 409 "role VET is not allowed, required: ADMIN"; ADMIN on a VET-only edge (start, hold, resume, READY) = 409. ADMIN may transition any appointment. ON_HOLD to IN_PROGRESS by ADMIN is a rollback (reason required), by the assigned VET a forward change (Assumption 10).
  - Audit format (plain text, Assumption 13): entityType `APPOINTMENT`, entityId = appointment id, oldValue = old status name, newValue = new status name, followed by ` (reason: <reason>)` when a reason was given (e.g. `CANCELLED (reason: Owner moved abroad)`). Action from `Transition.kind()`: ROLLBACK is `STATUS_ROLLBACK`, FORWARD and CANCEL are `STATUS_CHANGE`. The reason is included whenever supplied, also on forward edges (for example ON_HOLD).
  - Flow: `saveAndFlush` first (so the `@Version` check fails inside the request and is not deferred to commit), then `AuditService.record`. A rejected transition throws in `decide` before any write. `cancellationReason` is stored only for `TransitionKind.CANCEL`. No locking beyond `@Version`.
  - `AppointmentService.transition` references no `AppointmentStatus` constant (target comes from the DTO, old/new from the entity); `StatusAuthorityTest` still passes. No status names in strings or JPQL were added (the only status strings are in tests and in the 409 messages built by the state machine).
  - `GlobalExceptionHandler` maps the parent `org.springframework.dao.OptimisticLockingFailureException` (covers `ObjectOptimisticLockingFailureException`) to 409 with the message "The appointment was modified concurrently, reload and retry"; it also logs a warning. This is the shared message for INC-12 and INC-13.
  - `AppointmentService.normalize` now returns null for a null input (it was previously only called with non-null values).
  - `anAuditFailureRollsTheStatusChangeBack` proves atomicity: a failing `AuditService.record` (spy, stubbed inside a transaction because the method is MANDATORY) gives 500 and leaves status, version and audit rows unchanged.
  - Stale `target/surefire-reports/*AppointmentTransitionIntegrationTest*` files exist from an older run; there is no such source file now.
- Blockers: none

Orchestrator: INC-11 committed after 1 attempt(s); review Medium findings: none. Notes for later increments: the READY to PAID non-zero-balance test in `AppointmentTransitionHooksTest` stubs the balance through a Mockito spy because the balance is still a placeholder, so INC-13 must replace it with real line items and payments; the optimistic-lock 409 message names "appointment" (fine while only `Appointment` has `@Version`); `AppointmentTransitionHooksTest` uses three `@MockitoSpyBean` fields and therefore its own cached Spring context (about 9 s extra)

## INC-12: Line items, prescriptions, total and balance
- Result: completed
- Files changed:
  - main: `appointment/LineItem.java`, `appointment/Prescription.java`, `appointment/LineItemRequest.java`, `appointment/PrescriptionRequest.java`, `appointment/LineItemResponse.java`, `appointment/PrescriptionResponse.java`, `appointment/AuditValues.java`, `appointment/AppointmentItemService.java` (all new); `appointment/Appointment.java` (collections, real `getTotal`/`getBalance`), `appointment/AppointmentResponse.java` (`lineItems`, `prescriptions`, `withVersion`), `appointment/AppointmentRepository.java` (`findByIdForVersionIncrement`), `appointment/AppointmentController.java` (4 endpoints), `catalog/ServiceItemRepository.java`, `catalog/MedicationRepository.java`, `catalog/ServiceItemService.java`, `catalog/MedicationService.java` (delete guard), `application.properties` (`default_batch_fetch_size=50`)
  - test: `appointment/AppointmentLineItemTest.java` (new, 32 runs), `appointment/AppointmentPrescriptionTest.java` (new, 14 runs), `appointment/AppointmentTransitionHooksTest.java` (+4 tests), `appointment/statemachine/StatusNameAuthorityTest.java` (new, 4 tests)
  - `.claude/context/PLAN.md` (INC-12 status only)
- Tests run:
  - `./mvnw test -Dtest=AppointmentLineItemTest`: first run 1 failure (response `version` lagged, see Decisions), fixed
  - `./mvnw test -Dtest='StatusNameAuthorityTest,StatusAuthorityTest,AppointmentLineItemTest,AppointmentPrescriptionTest,AppointmentTransitionHooksTest'`: 66 tests, 0 failures
  - `./mvnw verify`: 655 tests, 0 failures, BUILD SUCCESS (baseline 601, +54)
- Completion criteria:
  - [x] Service 50.00 x 2 plus medication 10.00 x 3 gives total 130.00 and balance 130.00 in the response and on a fresh GET (evidence: `AppointmentLineItemTest.addingAServiceAndAMedicationGivesTotalAndBalanceOf130`)
  - [x] Unit price copied: after an ADMIN sets the service to 80.00 the existing item stays 50.00, total unchanged, a new item uses 80.00 (evidence: `theUnitPriceIsCopiedWhenTheItemIsAdded`)
  - [x] Remove recalculates; each add and remove writes exactly one audit row (APPOINTMENT, appointment id, acting employee) with exact `total=<amount>, balance=<amount>` old and new strings (evidence: `removingAnItemRecalculatesTheTotalAndEachChangeWritesOneAuditRow`); failing `AuditService.record` rolls the add back (and the removal) (evidence: `AppointmentTransitionHooksTest.anAuditFailureRollsTheLineItemAddBack`, `anAuditFailureRollsTheLineItemRemovalBack`)
  - [x] `total` and `balance` scale 2 in JSON (`0.00` without items) and the response `version` increases after each add and remove, matching the database (evidence: `totalAndBalanceHaveScaleTwoEvenWithoutLineItems`, `theVersionInTheResponseIncreasesAfterEachAddAndRemove`)
  - [x] READY to PAID with a real line item is 409 and the status stays READY (evidence: `payingWithARealLineItemReturns409AndKeepsTheStatus`)
  - [x] Strengthened scan passes on current `src/main` with an empty allow-list; its self-test catches `case READY:`, a JPQL literal with `status in ('CLOSED')`, `valueOf("READY")`, text blocks, and ignores comments and look-alike words (evidence: `StatusNameAuthorityTest`, 4 tests)
  - [x] BOOKED, READY, PAID, CLOSED, CANCELLED give 409 with no audit row for line items (add and remove) and prescriptions; CHECKED_IN, IN_PROGRESS, ON_HOLD succeed (evidence: `returns409AndNoAuditRowWhenTheAppointmentIsNotEditable`, `addsAndRemovesWhileTheAppointmentIsEditable`, `removingAnItemIsRejectedWith409...`, and the same in `AppointmentPrescriptionTest`)
  - [x] Both or neither of `serviceId`/`medicationId` is 400, quantity 0 is 400 (evidence: `returns400WhenBothOrNeitherOfServiceIdAndMedicationIdAreGiven`, `returns400ForAQuantityOfZeroOrNoQuantity`)
  - [x] Another VET and the ADMIN get 403 (evidence: `anotherVetAndAnAdminGet403AndNothingChanges`, `AppointmentPrescriptionTest.anotherVetAndAnAdminGet403`)
  - [x] Deleting a service used by a line item is 409 (still exists), a medication used by a line item is 409, a medication used only by a prescription is 409, unreferenced ones delete with 204, and 204 after the item or prescription is removed (evidence: `aServiceUsedByALineItemCannotBeDeletedUntilTheItemIsRemoved`, `aMedicationUsedByALineItemCannotBeDeletedUntilTheItemIsRemoved`, `AppointmentPrescriptionTest.aMedicationUsedOnlyByAPrescriptionCannotBeDeletedUntilThePrescriptionIsRemoved`, `anUnreferencedServiceAndMedicationStillDeleteWith204`)
  - [x] A prescription is created, appears in the appointment response and is removed (evidence: `AppointmentPrescriptionTest.aPrescriptionIsCreatedShownInTheAppointmentAndRemoved`)
  - [x] `./mvnw verify` passes (655 tests)
- Decisions:
  - New `AppointmentItemService` (not added to `AppointmentService`) owns the four write methods; `AppointmentController` got the four endpoints, all `@PreAuthorize("hasRole('VET')")`. POST returns 201 with the updated `AppointmentResponse` (mirrors `POST /api/appointments`); DELETE returns 200 with the updated `AppointmentResponse` so the new total is visible.
  - Check order in `loadEditable`: Bean Validation 400 (before the service), appointment 404, not the assigned VET (an ADMIN or other VET) 403, `stateMachine.isEditable` 409, then lookups (service/medication 404, line item or prescription id of another appointment 404, performer 400). No status constant, case label or status string is used. Exactly-one rule: `@AssertTrue` on `LineItemRequest` (400 with a `details` entry) plus a defensive `BadRequestException` in the service; no new exception type. Performer: defaults to the acting VET; unknown or inactive employee is 400 (`BadRequestException`); any role is accepted if active.
  - Version increment: `AppointmentRepository.findByIdForVersionIncrement` (`@Lock(OPTIMISTIC_FORCE_INCREMENT)`) is used by all four write methods (prescriptions too, so a concurrent transition cannot overtake an edit). Hibernate applies the increment at commit, after the response is built, so the response reports `loaded version + 1` via `AppointmentResponse.withVersion` (the appointment row is not otherwise modified, so this equals the committed version; tests assert response equals DB). A concurrent change gives the shared 409 in both directions (`returns409WhenAnotherChangeCommitsWhileALineItemIsBeingAdded`, `aVersionIncrementOfALineItemChangeBetween...OfATransitionMakesItFailWith409`). INC-13 can reuse the lookup and `respond` logic (it is private in `AppointmentItemService`; extract or copy as needed).
  - `Appointment`: `@OneToMany(mappedBy, cascade ALL, orphanRemoval)` collections with `@OrderBy("id")`, exposed read-only; package-private `addServiceLineItem`, `addMedicationLineItem`, `removeLineItem`, `addPrescription`, `removePrescription`. `getTotal()` sums `LineItem.getLineTotal()` (scale 2, HALF_UP); `getBalance()` is `getTotal() - paidAmount()` where `paidAmount()` is a private zero until INC-13 (INC-13 only replaces that method with the payments sum). `LineItem` has a portable check constraint (exactly one of service/medication, via `@Table(check = @CheckConstraint)`, JPA 3.2) plus `quantity >= 1`; `Prescription` has `course_days >= 1`. A test shows the database itself rejects both and neither.
  - Audit: `AuditValues.totals(total, balance)` (package-private, `toPlainString()` at scale 2, `total=50.00, balance=50.00`) is called before the change and after `saveAndFlush`, then one `AuditService.record(APPOINTMENT, id, LINE_ITEM_ADDED|LINE_ITEM_REMOVED, old, new)` in the same transaction. Prescriptions write none.
  - List N+1: the list response also shows `lineItems` and `prescriptions` (same record). Instead of changing the list query, `spring.jpa.properties.hibernate.default_batch_fetch_size=50` in `application.properties` loads the lazy collections and the service, medication and performer proxies in batches (page size is capped at 100, so at most a few extra queries per page, not per row). List sort allow-list and VET restriction are untouched. Not asserted by a query-count test.
  - Delete guard: the existence checks are JPQL `@Query` methods `isReferenced(id)` on `ServiceItemRepository` and `MedicationRepository` (they name `LineItem` and `Prescription` only inside the query string), so `catalog` has no compile-time dependency on `appointment` and there is no cycle; the plan's alternative of `existsBy...` on the appointment repositories would have forced `catalog` to import `appointment`. `ServiceItemService.delete` and `MedicationService.delete` call it before deleting (409 "Service <code> is referenced and cannot be deleted" / "Medication <sku> ..."), and the `DataIntegrityViolationException` catch remains as the race fallback. The INC-06 temporary-FK-table tests still compile and pass unchanged (they now exercise the fallback path).
  - `StatusNameAuthorityTest` is a sibling of `StatusAuthorityTest` (reuses its `stripCommentsAndLiterals`); allow-list is empty (nothing legitimate found; `Appointment.java` only uses the `BOOKED` constant, which the existing test allow-lists). It has a staleness test for the allow-list.
  - New spy-based tests went into `AppointmentTransitionHooksTest` (same three spies, no extra Spring context). `AppointmentLineItemTest` and `AppointmentPrescriptionTest` use the default context.
  - `AppointmentTransitionHooksTest.returns409WhenPayingWithANonZeroBalance` is untouched (INC-13 replaces it). No existing test was changed.
- Blockers: none

Orchestrator: INC-12 committed after 1 attempt(s); review Medium findings: none. Notes for later increments: INC-13 must replace the private `Appointment.paidAmount()` zero placeholder and must handle the response `version` the same way as INC-12 (`AppointmentResponse.withVersion(loaded + 1)`, because OPTIMISTIC_FORCE_INCREMENT is applied at commit) if it reuses `findByIdForVersionIncrement`; Low review notes: no automated N+1 guard (only `default_batch_fetch_size=50`), `isReferenced` queries on the price-list repositories use a primitive boolean (a row deleted between `get()` and the check is an untested race), prescriptions have no concurrency test for the 409 race

## INC-13: Payments and the PAID guard
- Result: completed
- Files changed:
  - main: `appointment/Payment.java`, `appointment/PaymentRequest.java`, `appointment/PaymentResponse.java`, `appointment/AppointmentPaymentService.java` (all new); `appointment/Appointment.java` (`payments` collection, `getPayments`, package-private `addPayment`, real `getBalance`, `paidAmount()` placeholder removed), `appointment/AppointmentResponse.java` (`payments` field, `afterForcedIncrement`), `appointment/AppointmentItemService.java` (`respond` delegates to `afterForcedIncrement`), `appointment/AppointmentService.java` (`listPayments`, private `findReadable` shared with `get`), `appointment/AppointmentController.java` (2 endpoints)
  - test: `appointment/AppointmentPaymentTest.java` (new, 36 runs), `appointment/AppointmentTransitionHooksTest.java` (stubbed test rewritten, +5 tests)
  - `.claude/context/PLAN.md` (INC-13 status only)
- Tests run:
  - `./mvnw test -Dtest='AppointmentPaymentTest,AppointmentTransitionHooksTest,StatusAuthorityTest,StatusNameAuthorityTest'`: first run 1 failure (my own transition-race test hooked `CurrentUser.role()`, which runs before the balance is read, so the committed payment was already visible and the guard answered 409 for the balance), fixed by hooking `AppointmentStateMachine.decide` instead; second run of `AppointmentTransitionHooksTest`: 15 tests, 0 failures
  - `./mvnw verify`: 696 tests, 0 failures, BUILD SUCCESS (baseline 655, +41)
- Completion criteria:
  - [x] Total 130.00: 100.00 gives balance 30.00, 30.01 is 409, 30.00 gives balance 0.00, a further 0.01 is 409 (evidence: `AppointmentPaymentTest.paymentsReduceTheBalanceAndAnExcessIsRejectedUntilTheBalanceIsZero`)
  - [x] Exactly one audit row per payment, action `PAYMENT_REGISTERED`, acting employee, old/new exactly `total=130.00, balance=130.00` -> `total=130.00, balance=30.00` and `total=130.00, balance=30.00` -> `total=130.00, balance=0.00`; the rejected 30.01 adds none (evidence: `eachPaymentWritesExactlyOneAuditRowWithTheExactTotalsStrings`, `aRejectedPaymentLeavesNoPaymentAndNoAuditRow`)
  - [x] Failing `AuditService.record` (spy) leaves no payment, no audit row and the version unchanged (evidence: `AppointmentTransitionHooksTest.anAuditFailureRollsThePaymentBack`)
  - [x] Concurrency, deterministic HTTP level: a version bump committed in a `REQUIRES_NEW` transaction between the service's load and its flush gives 409 with the shared message, no payment row, no audit row, balance unchanged (evidence: `returns409AndAddsNothingWhenAnotherChangeCommitsWhileAPaymentIsBeingRegistered`); also with a line-item style forced increment (`returns409AndAddsNothingWhenALineItemChangeCommitsWhileAPaymentIsBeingRegistered`) and the other direction, a payment committed during a transition to PAID (`aPaymentCommittedBetweenTheLoadAndTheFlushOfATransitionToPaidMakesTheTransitionFailWith409`). Feasible, so no repository-level fallback was needed.
  - [x] No stubbed balance: the old spy test is rewritten with a real line item (2 x 25.50) and a real partial payment, and there is no spy forcing a balance anywhere; a search of `src/test` for `getBalance` finds nothing, and `new AppointmentStateMachine()` appears only in the pure unit test of the state machine (evidence: `AppointmentTransitionHooksTest.returns409WhenPayingWithANonZeroBalance`, `theContextCarriesTheRealBalanceOfTheLineItemsMinusThePayments`; `theServiceHandsTheCurrentSituationToTheStateMachine` kept unchanged)
  - [x] After a rollback READY to IN_PROGRESS of a fully paid appointment and the removal of the line item, the balance is -40.00 and a further payment is 409 ("Payment of 1.00 exceeds the outstanding balance -40.00"), READY to PAID is 409; raising the total again allows paying and PAID (evidence: `theBalanceIsNegativeAfterARollbackAndALineItemRemovalAndFurtherPaymentsAndPaidAreRejected`, `raisingTheTotalAgainAfterANegativeBalanceAllowsPayingAgain`)
  - [x] Amount 0, 0.00, -5.00, -0.01 are 400 with a `details` entry for `amount`; missing, null, non-numeric, 3 decimals, 11 integer digits and an empty body are 400; payments in every status except READY (BOOKED, CHECKED_IN, IN_PROGRESS, ON_HOLD, PAID, CLOSED, CANCELLED) are 409 with no payment, audit row or version change (evidence: `returns400ForAZeroOrNegativeAmount`, `returns400ForAMissingMalformedOrTooPreciseAmount`, `returns409AndWritesNothingWhenTheAppointmentDoesNotAcceptPayments`, `returns409ForAPaymentInProgressAndAfterPaid`)
  - [x] READY to PAID with balance 30.00 is 409 and the status stays READY; after paying in full READY to PAID is 200 and PAID to CLOSED is 200 (evidence: `payingWithABalanceOf30Returns409AndAfterPayingInFullThePaidAndClosedTransitionsSucceed`); a total of 0 can be paid without payments and rejects every payment (`aTotalOfZeroCanBePaidWithoutPaymentsAndRejectsEveryPayment`)
  - [x] A VET (assigned or not) gets 403 on POST payments, no token 401 (evidence: `aVetGets403OnPostAndNothingChanges`)
  - [x] Invariant: after a mixed sequence of adds, removes and payments across a rollback, the response `total` and `balance` (and the text, at scale 2) equal values computed with `JdbcTemplate` from the `line_items` and `payments` rows after every step (evidence: `totalAndBalanceAlwaysEqualTheValuesComputedFromTheRows`)
  - [x] ADMIN rollback PAID to READY keeps both payments and the balance stays 0.00 (evidence: `anAdminRollbackFromPaidToReadyKeepsThePaymentsAndTheBalanceStaysZero`)
  - [x] GET payments: ADMIN and the assigned VET get a plain list ordered by id, another VET 403, no token 401, unknown appointment 404; payments are embedded in the appointment response and the list (evidence: `anAdminAndTheAssignedVetListThePaymentsInOrderAndAnotherVetGets403`, `anAppointmentWithoutPaymentsListsAnEmptyArray`, `theAppointmentListShowsThePaymentsAndTheBalance`)
  - [x] Response `version` equals the database version after each payment commit (evidence: `theResponseVersionEqualsTheDatabaseVersionAfterEachPayment`)
  - [x] `./mvnw verify` passes (696 tests); `StatusAuthorityTest` and `StatusNameAuthorityTest` still pass
- Decisions:
  - New `AppointmentPaymentService.register` (own class, like `AppointmentItemService`). Check order: Bean Validation 400, appointment 404 (via `findByIdForVersionIncrement`), `stateMachine.canAcceptPayments` 409 ("Payments cannot be registered while the appointment is <status>"), amount greater than the balance 409 ("Payment of X exceeds the outstanding balance Y", Y can be 0.00 or negative). It names no status constant, case label or status string.
  - `POST /api/appointments/{id}/payments` is `hasRole('ADMIN')`, returns 201 with the updated `AppointmentResponse` (like line-item adds), whose `version` is the loaded version + 1 through the new `AppointmentResponse.afterForcedIncrement` (shared with `AppointmentItemService.respond`). `GET /api/appointments/{id}/payments` is `hasAnyRole('ADMIN','VET')` in the controller; `AppointmentService.listPayments` applies the same rule as `get` through a new private `findReadable` (ADMIN or assigned VET, else `AccessDeniedException` 403, 404 if missing). It is a plain, unpaginated list (`@OrderBy("id")` on the collection), so no sort mechanism.
  - `PaymentRequest(amount)`: `@NotNull`, `@DecimalMin("0.00", inclusive=false)`, `@Digits(integer=10, fraction=2)`; the service stores `amount.setScale(2)` (7.5 becomes 7.50). `Payment` has no setters; table `payments` with index on `appointment_id`, column `payment_date` (avoids the reserved word `date`), `precision 12 scale 2` and a portable check constraint `amount > 0` (a test shows the database rejects 0 and negative).
  - `Appointment.payments`: `@OneToMany(mappedBy, cascade = {PERSIST, MERGE})`, no orphan removal and no REMOVE cascade because payments are never deleted. `getBalance()` is `getTotal() - sum(payments)` at scale 2, the `paidAmount()` placeholder is gone.
  - Payment date: `LocalDate.now(clock)` with the injected `Clock` (`common.ClockConfig`, `Clock.systemUTC()`), documented in the service and entity Javadoc. The test asserts the date lies between the UTC dates read before and after the request.
  - Audit: `AuditService.record("APPOINTMENT", id, PAYMENT_REGISTERED, totals(total, balanceBefore), totals(total, balanceAfter))` after `saveAndFlush`, in the same `@Transactional` method.
  - Concurrency hooks in `AppointmentTransitionHooksTest` (same three spies, no extra context): the payment path has no `CurrentUser.role()` call (ADMIN is enforced by `@PreAuthorize`), so the payment race tests hook `AppointmentStateMachine.canAcceptPayments`, which the service calls right after loading. The transition-vs-payment race hooks `AppointmentStateMachine.decide` (after the balance was read, before the flush). These spies delegate to the real code; none changes a balance.
  - Test data in `AppointmentTransitionHooksTest.addBilledItem` adds the line item through the package-private `Appointment.addServiceLineItem` inside a `TransactionTemplate`, so a READY appointment can carry a real total without moving through the VET flow.
  - Existing assertions were not weakened; the only existing test changed is the stubbed `returns409WhenPayingWithANonZeroBalance` (rewritten, as required).
- Blockers: none

Orchestrator: INC-13 committed after 1 attempt(s); review Medium findings: none. Low notes carried forward: the payment date uses the UTC clock, so an evening payment in the clinic's local zone (UTC-3) can carry the next day's date (documented and tested); no automated N+1 guard for the appointment list (only `default_batch_fetch_size=50`); cosmetic over-long lines in `Appointment.java` and `AppointmentResponse.java`

## INC-14: Owner soft-delete guard and pet history
- Result: completed
- Files changed:
  - main: `common/OpenAppointmentChecker.java` (new interface), `appointment/OwnerOpenAppointmentChecker.java` (new, package-private implementation), `appointment/AppointmentRepository.java` (`existsByOwnerIdAndStatusIn`), `owner/OwnerService.java` (constructor takes the checker, `softDelete` guard), `appointment/AppointmentService.java` (`history`), `appointment/AppointmentController.java` (`GET /api/pets/{petId}/history`)
  - test: `appointment/AppointmentSeeder.java` (new test helper component), `appointment/OwnerDeleteGuardTest.java` (new, 17 runs), `appointment/PetHistoryTest.java` (new, 15 tests)
  - `.claude/context/PLAN.md` (INC-14 status only)
- Tests run:
  - `./mvnw test -Dtest='OwnerDeleteGuardTest,PetHistoryTest,StatusAuthorityTest,StatusNameAuthorityTest,OwnerControllerTest'`: 58 tests, 0 failures (first run)
  - `./mvnw verify`: 728 tests, 0 failures, BUILD SUCCESS (baseline 696, +32)
- Completion criteria:
  - [x] Owner with a pet whose appointment is BOOKED, CHECKED_IN, IN_PROGRESS, ON_HOLD, READY or PAID gets 409 and stays active (evidence: `OwnerDeleteGuardTest.returns409AndKeepsTheOwnerActiveWhileAPetHasAnOpenAppointment`, parameterized over every status except CLOSED and CANCELLED; `theOpenStatusesTestedHereAreExactlyTheNonTerminalOnes` pins that set to `openStatuses()`)
  - [x] Owner whose pets have only CLOSED or CANCELLED appointments, or none, or no pets, gets 200 with the owner body (evidence: `returns200WithTheOwnerBodyWhenThePetsHaveOnlyFinishedAppointments` (both statuses), `returns200WhenTheOwnerHasPetsWithoutAppointments`, `returns200WhenTheOwnerHasNoPets`; INC-04 `OwnerControllerTest` unchanged and green)
  - [x] After the deletion, owner and pets are absent from `/api/owners`, `/api/pets`, `/api/search`, while history (with anamnesis, diagnosis, prescriptions) and `GET /api/appointments/{id}` (pet and owner summaries populated, `owner.deleted` true) still work (evidence: `afterTheDeletionTheOwnerAndPetsAreHiddenButHistoryAndTheAppointmentRemain`)
  - [x] A directly soft-deleted pet still shows in the history and in `GET /api/appointments`; history of an active pet of a soft-deleted owner is 200; non-existent pet is 404 (evidence: `PetHistoryTest.aSoftDeletedPetStillShowsItsHistoryAndItsAppointmentsInTheList`, `theHistoryOfAnActivePetWhoseOwnerIsSoftDeletedIsReturned`, `returns404ForAPetThatDoesNotExist`; also `OwnerDeleteGuardTest.aPetSoftDeletedDirectlyDoesNotBreakItsExistingAppointments`)
  - [x] An owner with a soft-deleted pet that has an open appointment gets 409 (evidence: `returns409WhenASoftDeletedPetStillHasAnOpenAppointment`, pet deleted through the real endpoint); also one open pet among several, other owners' open appointments do not block, and deletion works after the last appointment is cancelled (`returns409WhenOnlyOneOfSeveralPetsHasAnOpenAppointment`, `anOpenAppointmentOfAnotherOwnerDoesNotBlockTheDeletion`, `theOwnerCanBeDeletedOnceTheLastOpenAppointmentIsFinished`)
  - [x] A VET sees only their own appointments of the pet; a VET with none gets 200 and an empty page (evidence: `aVetSeesOnlyTheirOwnAppointmentsOfThePet`, `aVetWithoutAppointmentsOfThePetGetsAnEmptyPageNotAnError`, `aVetStillGets404ForAPetThatDoesNotExist`)
  - [x] `?sort=bogus` is 400 naming `bogus` for ADMIN and VET, `?sort=owner.password` is 400, the sort is validated before the pet lookup (400 even for a non-existent pet), `?size=100000` gives `page.size` <= 100 (evidence: `returns400NamingAnUnknownSortPropertyForAnAdminAndForAVet`, `returns400ForANestedSortProperty`, `theSortIsValidatedBeforeThePetIsLookedUp`, `capsThePageSizeAtOneHundred`)
  - [x] The open-appointment query takes its statuses as a parameter from `openStatuses()` (no status string in the JPQL); `StatusAuthorityTest` and `StatusNameAuthorityTest` pass (evidence: both classes green, 6 and 4 tests)
  - [x] `./mvnw verify` passes (728 tests)
- Decisions:
  - Option (b) from the plan: the guard is the interface `common.OpenAppointmentChecker` (`boolean ownerHasOpenAppointments(Long ownerId)`), implemented by the package-private `appointment.OwnerOpenAppointmentChecker`, injected into `OwnerService` by constructor. `owner` imports only `common`, so the existing chain appointment -> pet -> owner has no cycle (the implementation depends on `AppointmentRepository` and `AppointmentStateMachine`, not on `AppointmentService`, so there is no bean cycle either). A single checker is injected (not a list), since there is only one rule; a `List` can replace it if a second guard is ever added.
  - Query: `select count(a) > 0 from Appointment a where a.pet.owner.id = :ownerId and a.status in :statuses`, with the statuses passed from `stateMachine.openStatuses()`. There is no filter on `pet.deleted`, so soft-deleted pets count. The guard runs after `get(id)` (so a missing or already deleted owner is still 404) and before `markDeleted`; 409 message "Owner <id> has open appointments and cannot be deleted".
  - History: `AppointmentService.history(petId, pageable)` is `@Transactional(readOnly = true)`: `SortProperties.validate(pageable, SORTABLE)` first (same allow-list as the appointment list: id, dateTime, status, createdAt), then `PetService.getIncludingDeleted`, then the existing `AppointmentRepository.search(null, null, vetId, petId, null, pageable)` (it already has the `@EntityGraph` for pet, owner, vet and admin; lazy collections load through `default_batch_fetch_size=50`), mapped with `AppointmentResponse::from` inside the transaction. VET gets `vetId = own id`, an ADMIN none. The controller method sits in `AppointmentController` with `hasAnyRole('ADMIN','VET')` and default sort `dateTime desc, id desc` (the list uses id ascending as tie-break; history uses descending so "newest first" is strict). No new repository query was needed for the history.
  - The sort check comes before the 404, so `?sort=bogus` on a non-existent pet is 400.
  - Pet soft delete is not guarded (TASK.md silent; recorded gap). It does not break appointments: confirmed by `aPetSoftDeletedDirectlyDoesNotBreakItsExistingAppointments`.
  - Test helper `AppointmentSeeder` is a `@Component` in the test `appointment` package (like `TestUsers`) so tests can use the package-private `Appointment.setStatus`/`addPrescription`; every call creates unique data (random phones, UUID names, new vets via `TestUsers`). No test assumes a global count or a page with more than 100 rows.
  - Not changed: `PetService`, `PetController`, existing tests.
- Blockers: none

Orchestrator: INC-14 committed after 1 attempt(s); review Medium findings: (1) owner soft delete and appointment creation can race: the guard is a check-then-act with no lock or version tie, so under concurrency an owner could end up soft-deleted with a BOOKED appointment (TASK.md does not require protection; candidate for INC-15 hardening via a pessimistic lock or `@Version` bump on the owner row); (2) `OwnerService` requires a single `OpenAppointmentChecker` bean, so any future slice test of the owner package needs a mock bean (all current tests are `@SpringBootTest`)

## INC-15: End-to-end flows, authorization sweep and test hygiene
- Result: completed
- Files changed:
  - New, `src/test/java/com/tomas/vetclinic/e2e`: `E2eClient.java` (black-box helper, records every response body), `EndToEndFlowsTest.java` (flows 1, 2, 3 plus the negative-balance test), `EndpointTable.java` (the single endpoint table), `AuthorizationSweepTest.java`, `EndpointTableCompletenessSelfTest.java` (plain JUnit), `ExposureAndProbeControllersTest.java`
  - New, `src/test/java/com/tomas/vetclinic/appointment`: `VetIsolationSweepTest.java`, `QueryCountTest.java` (both use the package-private `AppointmentSeeder`, so they sit in the `appointment` package)
  - Changed tests: `appointment/AppointmentTransitionHooksTest.java` (+1 prescription race test, new `MedicationRepository` field), `common/PagingAndSortingHardeningTest.java` (pet history and completeness), `search/SearchControllerTest.java` (wildcard test rewritten), hygiene fixes in `owner/OwnerControllerTest.java`, `pet/PetControllerTest.java`, `appointment/AppointmentControllerTest.java`
  - No production code changed: no sweep exposed a bug. `.claude/context/PLAN.md` (INC-15 status only), `.claude/context/PROGRESS.md`
- Tests run:
  - `./mvnw test -Dtest='EndToEndFlowsTest,AuthorizationSweepTest,EndpointTableCompletenessSelfTest'`: 118 tests, 0 failures (first run)
  - `./mvnw test -Dtest='VetIsolationSweepTest,QueryCountTest,ExposureAndProbeControllersTest,PagingAndSortingHardeningTest,AppointmentTransitionHooksTest,SearchControllerTest,OwnerControllerTest,PetControllerTest,AppointmentControllerTest'`: 159 tests, 0 failures (first run)
  - Mutation check of the N+1 guard: with `default_batch_fetch_size=1` the test failed (73 statements for the 12-row list against 7 for 3 rows), then the property was restored
  - `./mvnw verify`: 878 tests, 0 failures, BUILD SUCCESS (baseline 728, +150)
  - `./mvnw verify -Dsurefire.runOrder=reversealphabetical`: 878 tests, 0 failures, BUILD SUCCESS (the log shows the reverse order, `SecurityIntegrationTest` first and `VetClinicApplicationTests` last; no order dependence found)
- Completion criteria:
  - [x] Flow 1, 2 and 3 pass, with the audit consistency assertions and the no-`password` helper (evidence: `EndToEndFlowsTest.runsTheWholeVisitFromRegistrationToClosedAndKeepsTheHistoryAfterTheOwnerIsDeleted` (13 expected audit rows derived from the actions performed: 7 status changes, 3 line-item adds, 1 remove, 2 payments, none for the prescription or the notes; each row compared in order on action, old and new value, `employeeId`, `employeeUsername`, non-null `timestamp`; every response body of the flow checked for `password`), `cancelsFromBookedAndFromCheckedInWithAReasonAndNothingLeavesCancelled`, `rollsBackReadyAndPaidWithAReasonAndRefusesEverythingElse`, `removingALineItemAfterAPaymentLeavesANegativeBalanceAndRejectsFurtherPayments`)
  - [x] Authorization sweep passes for every row, completeness test passes on the real mappings, self-test shows a missing endpoint fails and is named (evidence: `AuthorizationSweepTest.returns401WithTheJsonErrorBodyWithoutAToken` (40 rows), `returns403WithTheJsonErrorBodyForARoleThatIsNotAllowed` (the 25 rows with a role that is not allowed: 20 ADMIN-only rows rejected for a VET and 5 VET-only rows rejected for an ADMIN; the 15 rows open to both roles have nothing to reject), `neverTurnsAnAllowedRoleAway`, `everyMappedEndpointHasARowInTheTable`, `everyRowOfTheTableIsAMappedEndpoint`; `EndpointTableCompletenessSelfTest.failsAndNamesTheEndpointThatIsMissingFromTheTable`)
  - [x] VET isolation sweep: 403 and status, version, audit rows, line items, prescriptions, payments and clinical notes unchanged after every rejected request; vet B sees empty list and history; vet A still succeeds (evidence: `VetIsolationSweepTest.anotherVetGets403OnEveryEndpointOfTheAppointmentAndNothingChanges` (10 requests), `anotherVetSeesNoneOfTheRowsInTheListAndTheHistory`, `theAssignedVetStillSucceedsOnItsOwnAppointment`)
  - [x] Probe controllers kept (decision below), `/test-` mapping check and exposure checks pass (evidence: `ExposureAndProbeControllersTest.noClassUnderSrcMainMapsAPathStartingWithTest`, `everyMappedTestPathBelongsToAClassFromTheTestClasspath`, `unauthenticatedRequestsToTheH2ConsoleAndAnActuatorEndpointAreRejected`, `anAdminFindsNeitherTheH2ConsoleNorAnActuatorEndpointOtherThanHealth`, `theH2ConsoleIsDisabledByConfiguration`, `anUnexpectedErrorBodyHasNoStackTraceClassNameOrExceptionText`)
  - [x] `PagingAndSortingHardeningTest` includes the pet history rows and the `Pageable` completeness test passes (evidence: `returns400NamingBogusAndNestedSortPropertiesOnEveryPageableHandler` and `clampsAnOversizedPageSizeOnEveryPageableHandler` over 9 endpoints including `GET /api/pets/{petId}/history`, `returns400ForAVetSortingThePetHistoryByAnUnknownProperty`, `everyHandlerWithAPageableParameterIsInTheTable`, `theTableOnlyHoldsEndpointsThatTakeAPageable`)
  - [x] N+1 test passes, prescription race test returns 409 (evidence: `QueryCountTest.theStatementCountOfTheListAndTheHistoryDoesNotGrowWithTheNumberOfRows`: list 7 statements and history 8 statements for both 3 and 12 appointments; `AppointmentTransitionHooksTest.returns409AndAddsNoPrescriptionWhenAnotherChangeCommitsWhileAPrescriptionIsBeingAdded`)
  - [x] No assertion in `SearchControllerTest` depends on an empty table or on other tests' data, and the hygiene grep finds no remaining global assumptions (evidence: `SearchControllerTest.likeWildcardsInTheQueryAreTreatedAsLiterals` rewritten, see Decisions; grep results below)
  - [x] `./mvnw verify` and `./mvnw verify -Dsurefire.runOrder=reversealphabetical` both pass (evidence: 878 tests, 0 failures in both)
- Decisions:
  - Probe controllers decision, fixed here: `ErrorProbeController` (`/test-errors/**`) and `SecurityProbeController` (`/test-security/**`) are kept because `GlobalExceptionHandlerTest` and `SecurityIntegrationTest` still use them (and the new exposure test uses `/test-errors/unexpected`). They live in `src/test`, not in the jar, and are excluded from the sweep and from the paging table. Two tests guard this: a source scan that no file under `src/main/java` contains a `"/test-..."` literal, and a check that every handler mapped under `/test-` comes from the `test-classes` directory (and that the two probes are actually registered, so the check is not vacuous).
  - The endpoint table (`EndpointTable.rows()`) is the single source for the 401, 403, allowed-role and completeness checks. It has 41 rows (login is the only public one). Comparison ignores path variable names (`{id}` equals `{petId}`). A second test reports table rows that no longer have a mapping. Bodies come from suppliers so allowed calls (for example `POST /api/owners`) never collide on phone, code, SKU or username. The sweep adds a check that an allowed role is never answered with 401 or 403 (arbitrary ids give 400, 404 or 201, never a security status).
  - No row had to move to the VET isolation sweep: with a valid body and arbitrary ids, every row answers 403 deterministically from the role (the per-vet 403 of the service only applies when the role is allowed, which is what `VetIsolationSweepTest` covers with a real appointment).
  - The `Pageable` table lists 9 endpoints (the plan counted 8 `SortProperties.validate` call sites; the handlers are the 8 lists plus the pets-of-owner list, 9 in total). The table-driven tests resolve `{ownerId}` and `{petId}` with a real owner and pet. The existing helper `createOwner` used the fixed phone `555-0100`, which would give 409 on a second call, so it now generates a random phone (no assertion changed).
  - Flow 1 also adds a mistaken third line item and removes it, so the audit block covers `LINE_ITEM_REMOVED` as well (13 rows). Audit rows are read newest first from the API and reversed to compare with the actions in the order performed.
  - The wildcard test now creates two owners: `Wildcard Owner <t>` (not found by `%<t>` or `Wildcard_Owner <t>`, found by its exact name) and `Literal%Owner_<t>` (found by its own literal name, not found by `Literal_Owner%<t>`), and only a 200 is asserted for a lone `%` and a lone `_`.
  - Hygiene grep (`hasSize(0)`, `size=` 200 or more, `totalElements` constants, `content.length()`, `findAll`, `count`): every other `hasSize(0)`, `content.length()` and `totalElements` assertion is narrowed by a unique filter (unique entity type, marker, pet id, owner id, vet id or unique token). Fixed: `OwnerControllerTest.deleteReturns200WithDeletedOwnerAndHidesItFromGetAndList` (`size=500` became `size=100&sort=id,desc`), `PetControllerTest` list helper (`size=500` became `100`) and the delete-hides-pet test (now `sort=id,desc`), `AppointmentControllerTest` list helper (`size=500` became `100`; its callers are filtered or sort by id descending). Date windows: only `AppointmentControllerTest.listFiltersByDateRange` runs an unfiltered range query (year 2091); all other classes use 2030 to 2033 dates and never query by range, so no two classes share a window.
  - `QueryCountTest` has its own Spring context (statistics property). Standalone it took about 33 s including the JVM and JPA start-up, and about 5 s inside the full run (above the roughly 15 s mentioned in the plan only when run alone; kept as the plan says). Appointments in it each have their own service, medication and performer so a per-row query would show.
  - `VetIsolationSweepTest` and `QueryCountTest` are in the `appointment` package because `AppointmentSeeder` and `Appointment.addServiceLineItem`, `addPrescription` and `addPayment` are package-private. Flow tests go through HTTP only and live in `e2e`.
  - Prescription race: the existing `CurrentUser.role()` spy hooks the prescription path (called by `AppointmentItemService.loadEditable` after the load), so the new test was added to `AppointmentTransitionHooksTest` (same three spies, no extra context). Result is the shared 409 message, no prescription row, version 1, no audit row.
  - Production bug search: none found. Unknown paths (`/h2-console`, `/actuator/env`) answer 404 in the JSON format for an authenticated user (the catch-all handler maps Spring's 4xx `ErrorResponse` exceptions) and 401 without a token.
- Blockers: none

Orchestrator: INC-15 committed after 1 attempt(s); review Medium findings: none. Low notes: `QueryCountTest` needs its own Spring context (about 33 s standalone, about 5 s inside the full run); the `/test-` source scan depends on the working directory (`src/main/java`); `VetIsolationSweepTest` payment row is a role 403, not a vet-isolation check

## INC-16: Security and employee hardening, final gate
- Result: completed
- Files changed:
  - src/main/java/com/tomas/vetclinic/security/AuthService.java (one `matches` per attempt, dummy hash)
  - src/main/java/com/tomas/vetclinic/security/ProdConfigurationValidator.java (new)
  - src/main/java/com/tomas/vetclinic/employee/EmployeeService.java, EmployeeRepository.java (`countByRoleAndActiveTrue`)
  - src/main/resources/application.properties (comment only, defaults unchanged)
  - src/test/java/com/tomas/vetclinic/security/AuthServiceTest.java, ProdConfigurationValidatorTest.java (new), SecurityIntegrationTest.java (one test added, no existing assertion changed)
  - src/test/java/com/tomas/vetclinic/employee/EmployeeServiceLastAdminTest.java, EmployeeAdminGuardIntegrationTest.java (new)
- Tests run:
  - `./mvnw test -Dtest='AuthServiceTest,ProdConfigurationValidatorTest,EmployeeServiceLastAdminTest,EmployeeAdminGuardIntegrationTest,SecurityIntegrationTest,EmployeeControllerTest'`: 66 tests, 2 errors on the first run (Mockito stubbing a spy inside `thenReturn`, fixed in the test), then `AuthServiceTest` 5 tests, 0 failures
  - `./mvnw clean verify`: `Tests run: 907, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS
  - `./mvnw verify -Pcoverage`: `Tests run: 907, Failures: 0, Errors: 0, Skipped: 0`, "All coverage checks have been met.", BUILD SUCCESS; JaCoCo csv lines covered 1108, missed 20 (98.2%)
  - `./mvnw verify -Dsurefire.runOrder=reversealphabetical`: `Tests run: 907, Failures: 0, Errors: 0, Skipped: 0`, BUILD SUCCESS
  - Manual start: `./mvnw spring-boot:run` in the background; `GET /actuator/health` returned `{"groups":["liveness","readiness"],"status":"UP"}`; `POST /api/auth/login` with `admin` / `admin123` returned 200 with `{"token":"eyJhbGciOiJIUzI1NiJ9...","tokenType":"Bearer","expiresAt":"2026-12-24T18:27:02.891433200Z","role":"ADMIN"}`; a wrong password returned 401. The process tree (PID 8852) was then terminated; port 8080 was confirmed free and no java process was left.
- Completion criteria:
  - [x] Login timing: `matches` called exactly once for unknown user, inactive employee, wrong password (and valid login), three 401 bodies identical apart from `timestamp`, valid login 200 with token (evidence: AuthServiceTest.checksThePasswordExactlyOnceWhenTheUsernameIsUnknown, ...WhenTheEmployeeIsInactive, ...WhenThePasswordIsWrong, ...AndIssuesATokenWhenCredentialsAreValid; SecurityIntegrationTest.returnsIdentical401BodiesForUnknownUserInactiveEmployeeAndWrongPassword, returns200WithTokenWhenCredentialsAreValid)
  - [x] Prod validator: fails naming `app.jwt.secret`, fails naming `app.bootstrap.admin.password`, accepts when both are overridden (secret of at least 32 bytes), accepts defaults without `prod`; the normal suite context is unaffected (evidence: ProdConfigurationValidatorTest, 8 tests including the ApplicationContextRunner cases; the full suite does not activate `prod`)
  - [x] Last-admin guard: own-role change via PUT returns 409 and the role is unchanged; demote or deactivate (PUT) and deactivate (DELETE) of the only active ADMIN is 409 naming the rule with data unchanged; two active admins allow demoting the other (200); own username and fullName change is 200 (evidence: EmployeeAdminGuardIntegrationTest.returns409AndKeepsTheRoleWhenAnAdminChangesTheirOwnRole, returns200WhenAnAdminDemotesAnotherAdminWhileTwoActiveAdminsExist, returns200WhenAnAdminChangesTheirOwnUsernameAndFullName; EmployeeServiceLastAdminTest.returns409WhenDemotingTheOnlyActiveAdminViaUpdate, returns409WhenDeactivatingTheOnlyActiveAdminViaUpdate, returns409WhenDeactivatingTheOnlyActiveAdminViaDelete)
  - [x] `./mvnw clean verify` passes (evidence: 907 tests, 0 failures)
  - [x] `./mvnw verify -Pcoverage` passes the 80% line gate (evidence: "All coverage checks have been met", 98.2%)
  - [x] `./mvnw verify -Dsurefire.runOrder=reversealphabetical` passes (evidence: 907 tests, 0 failures)
  - [x] Manual start: health UP and admin login returns a token (evidence: output recorded above)
- Decisions:
  - Dummy hash: `AuthService` computes `passwordEncoder.encode(UUID.randomUUID())` once in its constructor with the injected encoder, so the cost factor matches. An unknown or inactive user is checked against it, and the result is a failure regardless of the match.
  - Dev defaults stay in `application.properties` only. `ProdConfigurationValidator` (`@Component @Profile("prod")`, throws `IllegalStateException` from its constructor) reads the default secret and admin password from the packaged `application.properties` on the classpath, so they are defined in one place and not copied into Java.
  - Last-admin guard: own-role rule (id equals `CurrentUser.id()` and role differs) is checked after the existing self-deactivation guard, so self-deactivation keeps its message. The last-admin rule triggers only when the target is an active ADMIN, the change leaves it not an active ADMIN, and `countByRoleAndActiveTrue(ADMIN)` is 1 or less. Inactive admins and VETs are not affected. The "only active ADMIN" cases are covered by a Mockito service unit test, because the shared test database always holds several active admins; no real admins are deactivated in integration tests.
  - No new locking for concurrent demotions (not required by the plan).
- Blockers: none

Orchestrator: INC-16 committed after 1 attempt(s); review Medium findings: (1) `ProdConfigurationValidator` fails open: if the packaged `application.properties` ever loses the `app.jwt.secret` or `app.bootstrap.admin.password` key, the default is null, the null guard skips the check and prod starts unprotected (fix: throw `IllegalStateException` when either packaged default is null or blank); (2) no lock protects concurrent demotions, so two admins demoting each other at the same moment can both pass the count check and leave zero active ADMINs (known limitation, not required by the plan); (3) the only-active-admin 409 cases are tested with a mocked repository only, with no integration test of service, repository and 409 mapping together. Low: no test proves the dummy-hash value cannot authenticate
