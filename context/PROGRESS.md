# Implementation Progress

One entry per increment, appended by the implementation agent after each run.

## INC-01: Foundations - error handling, configuration, health
- Result: completed
- Files changed:
  - src/main/resources/application.properties
  - src/main/java/com/tomas/vetclinic/common/ApiException.java
  - src/main/java/com/tomas/vetclinic/common/NotFoundException.java
  - src/main/java/com/tomas/vetclinic/common/ConflictException.java
  - src/main/java/com/tomas/vetclinic/common/BusinessRuleException.java
  - src/main/java/com/tomas/vetclinic/common/ErrorResponse.java
  - src/main/java/com/tomas/vetclinic/common/GlobalExceptionHandler.java
  - src/main/java/com/tomas/vetclinic/common/BaseEntity.java
  - src/test/java/com/tomas/vetclinic/common/ErrorTestController.java (throwaway, to be removed in INC-15)
  - src/test/java/com/tomas/vetclinic/common/ErrorHandlingIntegrationTest.java
  - context/PLAN.md (INC-01 status only)
- Tests run: `./mvnw test -Dtest=ErrorHandlingIntegrationTest`: 12 tests, 0 failures. `./mvnw verify`: 13 tests, 0 failures, BUILD SUCCESS.
- Completion criteria:
  - [x] GET /actuator/health returns 200 with {"status":"UP"} (evidence: ErrorHandlingIntegrationTest.healthEndpointReturnsUp)
  - [x] Invalid body gives 400 with populated details and message (evidence: returns400WithFieldDetailsForInvalidBody)
  - [x] NotFoundException gives 404 (evidence: returns404ForNotFoundException)
  - [x] ConflictException gives 409 (evidence: returns409ForConflictException; also returns409ForBusinessRuleException and returns409ForDataIntegrityViolationWithoutLeakingSqlDetails)
  - [x] Malformed JSON body gives 400 (evidence: returns400ForMalformedJsonBody)
  - [x] All error tests assert the Assumption 4 JSON shape (evidence: assertErrorShape helper checks timestamp, status, error, message, path, details)
  - [x] ./mvnw verify passes (evidence: 13 tests, 0 failures)
- Decisions:
  - `BusinessRuleException` extends `ConflictException` (409 subtype). `ApiException` is abstract and carries an `HttpStatus`.
  - `ErrorResponse` nests a `FieldDetail(field, message)` record. `details` is always present (empty list when not field-related).
  - Besides the handlers listed in PLAN.md, the handler also covers `HandlerMethodValidationException` (Spring 7 raises it for `@Min` etc. on request parameters, 400 with details). Spring's own 4xx exceptions (unknown path 404, unsupported method 405, unsupported media type 415, ...) keep their status in the shared error format instead of falling into the 500 catch-all. Only unexpected errors return 500 (message "Unexpected error", no stack trace in the body, logged server side).
  - Spring Boot 4 uses Jackson 3: the ISO date setting is `spring.jackson.datatype.datetime.write-dates-as-timestamps=false` (the old `spring.jackson.serialization.write-dates-as-timestamps` key breaks context startup).
  - `BaseEntity` uses `GenerationType.IDENTITY` and sets `createdAt` (`Instant`) in `@PrePersist`, so no JPA auditing is enabled.
  - H2 console explicitly disabled (`spring.h2.console.enabled=false`), actuator exposure limited to `health` with details hidden. The datasource URL is a named in-memory DB (`jdbc:h2:mem:vetclinic;DB_CLOSE_DELAY=-1`).
  - The test controller is mapped under `/test-errors/**` and is picked up by component scanning in every `@SpringBootTest`. INC-02 must make sure these test paths are not blocked by security in the tests that use them (or the controller is adjusted).
  - The catch-all `Exception` handler would also catch Spring Security `AccessDeniedException` thrown from method security. INC-02 should add explicit handling (403/401) when it introduces `@PreAuthorize`.
- Blockers: none
