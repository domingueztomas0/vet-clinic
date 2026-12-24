# Vet Clinic API

Backend REST API for a veterinary clinic. Requirements live in `TASK.md` (source of truth), the plan in `.claude/context/PLAN.md`, progress in `.claude/context/PROGRESS.md`.

## Commands

- Full build and all tests: `./mvnw verify`
- Full build with the coverage gate (80% lines): `./mvnw verify -Pcoverage`
- Run one test class: `./mvnw test -Dtest=ClassName` (always this form, no `-q` before `test`)
- Start the app: `./mvnw spring-boot:run`, then `GET http://localhost:8080/actuator/health`

## Stack

Java 21, Spring Boot, Maven wrapper, Spring Web, Spring Data JPA, Bean Validation, Spring Security with JWT, H2 in-memory database, JUnit 5, JaCoCo.

## Conventions

- Base package `com.tomas.vetclinic`, organized by feature plus `common`, `security` and `audit`, as decided in PLAN.md Assumptions.
- Controllers never expose JPA entities: DTOs are Java records.
- All errors use the shared JSON error format and status mapping from PLAN.md (Assumption 4).
- Money is `BigDecimal`, compared with `compareTo`.
- Appointment status rules live only in the state machine component.
- Shared helpers go in `common`, never in another feature package.

## Constraints

- One increment at a time, nothing outside its scope.
- Never modify `TASK.md`. In `PLAN.md`, only the implementation agent changes Status lines and only the planner rewrites increments.
- Only the orchestrator creates git commits. Never push.
- Use the Write and Edit tools for file changes, not `sed` or `cat >`.
