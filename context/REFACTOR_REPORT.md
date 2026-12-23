# Refactor Report

Scope: `src/main/java`. Behavior-preserving refactorings only. `./mvnw verify` was green before the changes (466 tests) and after them (466 tests, 0 failures). No test was modified. No dependency was added.

Summary: 10 findings, 4 applied, 6 not applied (one of them outdated).

## Findings (ordered by impact)

### 1. Blank-to-null text normalization duplicated seven times
- Location: `EmployeeService`, `MedicationService`, `PetService`, `OwnerService`, `AppointmentService`, `SearchService` and `AuditService`. The copies were named `normalize` and `trimToNull`, and `AuditService` had an inline copy.
- Problem: the same "blank becomes null, otherwise trim" logic was copied seven times under three names.
- Proposed change: one shared helper, `TextSupport.blankToNull`, in `common`. The seven copies now call it.
- Risk: low. The logic is identical in every copy.
- Status: **applied**

### 2. Appointment status rule outside the state machine
- Location: `OwnerService` (`FINISHED_STATUSES = EnumSet.of(CLOSED, CANCELLED)`), used in the soft-delete guard (`existsOpenForOwner`).
- Problem: it hard-codes which appointment statuses are final. CLAUDE.md says appointment status rules live only in the state machine component.
- Proposed change: add `AppointmentStateMachine.terminalStatuses()`, which returns the statuses with no outgoing edge in the transition table. `OwnerService` calls it and the local constant is removed.
- Risk: low. For the current table the result is `{CLOSED, CANCELLED}`, the same set as before. The state machine gains one public method.
- Status: **applied**

### 3. Vet-ownership access check duplicated
- Location: `AppointmentService` (read check and clinical-notes edit, two places), `AppointmentItemService` and `AppointmentPaymentService`.
- Problem: the rule "a vet only reads or changes their own appointments" was written inline in four places.
- Proposed change: new package-private `appointment/AppointmentAccess` with `requireReadable` and `requireAssignedVet`. `AppointmentPaymentService` no longer needs `CurrentUser`.
- Risk: low. HTTP statuses and messages are unchanged. The existing integration tests cover the 403 cases.
- Status: **applied**

### 4. Audit plumbing: constant reached across classes and a pass-through method
- Location: the `AUDIT_ENTITY_TYPE = "APPOINTMENT"` constant on `AppointmentService`, used by `AppointmentItemService` and `AppointmentPaymentService`. Also the private `AppointmentItemService.describeAmounts`.
- Problem: the item and payment services depended on another service for a constant. `describeAmounts` only forwarded to `AmountsAudit.describe`.
- Proposed change: move the constant to `Appointment.AUDIT_ENTITY_TYPE`. Remove `describeAmounts` and call `AmountsAudit.describe` directly.
- Risk: low. Pure move and inline.
- Status: **applied**

### 5. Package cycles through `appointment`
- Location: `catalog` (`ServiceItemService`, `MedicationService`) and `owner` (`OwnerService`) import `appointment` repositories. `appointment` imports `catalog`, `pet` and `owner`.
- Problem: feature packages depend on each other in both directions.
- Proposed change: move the "is this referenced" checks behind a shared abstraction in `common`, or invert the dependency.
- Risk: medium. It changes the structure of several services, and INC-12 and INC-14 recorded the current direction as a deliberate decision.
- Status: **not applied**. It is a design change, not a small behavior-preserving refactoring, and it goes against recorded decisions.

### 6. Error timestamp ignores the injectable `Clock`
- Location: `common/GlobalExceptionHandler.java:127` (`Instant.now()`). `BaseEntity.java:28` also uses `Instant.now()`.
- Problem: services use the injected `Clock`, but the error handler does not.
- Proposed change: inject `Clock` into `GlobalExceptionHandler`.
- Risk: low to medium. Tests that use a fixed clock could observe different error timestamps.
- Status: **not applied**. It could change what tests observe, which is hard to rule out within the "no behavior change" rule.

### 7. Uniqueness check followed by save repeated in every service
- Location: `OwnerService` (phone, lines 35 and 56), `PetService` (chip, 33 and 61), `ServiceItemService` (code, 27 and 49), `MedicationService` (SKU, 32 and 55), `EmployeeService` (username, 30 and 52).
- Problem: the same "exists, then 409" pattern appears in five services, on create and on update.
- Proposed change: a generic helper in `common`.
- Risk: medium. The repositories, field names and messages differ, so the helper would need more parameters than it saves.
- Status: **not applied**. The abstraction would cost more than the duplication it removes.

### 8. Redundant employee lookups
- Location: `AppointmentService.java:62` (`employeeRepository.findById(currentUser.id())` to reload the acting admin) and `AppointmentItemService.java:137` (`findById(id)` for the performer).
- Problem: each reloads an employee. The first could use data already in `CurrentUser`.
- Proposed change: pass the reference or resolve it in one place.
- Risk: low to medium. Each lookup is small and clear, and the entity is needed for the relationship.
- Status: **not applied**. Low value.

### 9. `Page` returned directly from controllers (outdated)
- Location: list endpoints in the controllers.
- Original concern: Spring Data warns that the JSON shape of a returned `Page` is not guaranteed to be stable.
- Current state: this is already handled. Page serialization through DTOs is enabled globally with `@EnableSpringDataWebSupport(pageSerializationMode = PageSerializationMode.VIA_DTO)` in `VetClinicApplication.java:9`, so the JSON shape is stable.
- Proposed change: none.
- Risk: none.
- Status: **not applied**. The finding is outdated and needs no action.

### 10. `context/PROGRESS.md` referenced `CatalogSupport`
- Location: `context/PROGRESS.md`, INC-06 and INC-07 entries (the class is now `common/QuerySupport`).
- Problem: stale class name and package.
- Proposed change: update the references to `common/QuerySupport`.
- Risk: none (documentation).
- Status: **not applied** by the refactor agent, because its rules forbid editing `PROGRESS.md`. It was updated manually afterwards at the developer's request.
