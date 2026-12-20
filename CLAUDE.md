# Vet Clinic API

Backend REST API for a veterinary clinic. Requirements live in `TASK.md` (source of truth), the implementation plan in `context/PLAN.md`, and progress in `context/PROGRESS.md`.

## Commands

- Full build and all tests: `./mvnw verify` (PowerShell: `.\mvnw.cmd verify`)
- Run one test class: `./mvnw test -Dtest=ClassName`
- Run one test method: `./mvnw test -Dtest=ClassName#methodName`
- Always run tests as `./mvnw test -Dtest=...` (no `-q` flag before `test`)
- Start the app: `./mvnw spring-boot:run`, then `GET http://localhost:8080/actuator/health`

## Stack

Java 21, Spring Boot, Maven wrapper, Spring Web, Spring Data JPA, Bean Validation, Spring Security with JWT, H2 in-memory database, JUnit 5.

## Conventions

- Base package `com.tomas.vetclinic`, organized by feature (`owner`, `pet`, `appointment`, ...) plus `common`, `security` and `audit`. Follow the layout decided in PLAN.md Assumptions.
- Controllers never expose JPA entities: use DTOs (Java records) for requests and responses.
- All errors use the shared JSON error format and HTTP status mapping defined in PLAN.md (Assumption 4).
- Money is `BigDecimal`. Never use `double` or `float` for amounts.
- Appointment status rules live only in the state machine component. Never check transitions with scattered `if` statements.

## Constraints

- Work on one increment at a time. Do not implement anything outside the current increment's scope.
- Never modify `TASK.md`. In `PLAN.md`, only change an increment's `Status` line.
- Do not add Maven dependencies unless the current increment requires them.
- Every increment must leave `./mvnw verify` green.
- Do not create git commits: the developer reviews and commits each increment.
