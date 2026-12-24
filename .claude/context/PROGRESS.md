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
