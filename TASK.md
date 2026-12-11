# TASK: Veterinary Clinic Management API

## 1. Application overview

A backend REST API to manage the daily operations of a veterinary clinic: pet owners, pets, appointments, services, medications, prescriptions and payments. It replaces paper records and spreadsheets with a single system that keeps the full medical history of each pet and gives every appointment a clear, auditable lifecycle.

This document defines **what** the system must do. Implementation is planned separately in `context/PLAN.md`.

## 2. User roles

Only clinic staff log in to the system.

| Role | Responsibilities |
|---|---|
| `ADMIN` (administrator / reception) | Manages owners, pets, employees, services and medications. Creates and schedules appointments, checks pets in, registers payments, cancels appointments, and is the only role allowed to roll back an appointment status. |
| `VET` (veterinarian) | Sees appointments assigned to them. Records anamnesis, diagnosis, examination notes, line items and prescriptions. Moves their appointments through the clinical states. |

The **pet owner** is a data entity (a clinic client), not a system user. Owners do not log in.

## 3. Domain model

- **Owner**: full name, phone (unique), email, soft-delete flag. One owner has many pets.
- **Pet**: name, species (`DOG`, `CAT`, `OTHER`), breed, sex, date of birth, weight, color, chip number (unique, optional), owner, soft-delete flag.
- **Employee**: full name, role (`ADMIN`, `VET`), specialization (for vets, e.g. therapist, surgeon, dentist), username, password hash, active flag.
- **Service** (price list): code (unique), name, duration in minutes, price.
- **Medication**: SKU (unique), name, dosage form, purchase price, sale price.
- **Appointment** (core entity): date and time, pet, assigned vet, responsible admin, owner's complaint, anamnesis, diagnosis, examination notes, status, cancellation reason, line items, prescriptions, payments, calculated total and balance.
- **LineItem**: appointment, either a service or a medication, quantity, unit price (copied from the price list at the moment it is added), performer (employee).
- **Prescription**: appointment, medication, dosage, frequency, course duration in days.
- **Payment**: appointment, amount, date.
- **AuditLog**: entity type, entity id, action, old value, new value, employee, timestamp.

## 4. Appointment lifecycle (state machine)

```mermaid
stateDiagram-v2
    [*] --> BOOKED
    BOOKED --> CHECKED_IN
    CHECKED_IN --> IN_PROGRESS
    IN_PROGRESS --> ON_HOLD
    ON_HOLD --> IN_PROGRESS
    IN_PROGRESS --> READY
    READY --> PAID
    PAID --> CLOSED
    BOOKED --> CANCELLED
    CHECKED_IN --> CANCELLED
    CLOSED --> [*]
    CANCELLED --> [*]
```

| Transition | Allowed roles | Guard (condition) |
|---|---|---|
| BOOKED → CHECKED_IN | ADMIN | Pet and owner are not soft-deleted |
| CHECKED_IN → IN_PROGRESS | VET (assigned vet only) | — |
| IN_PROGRESS → ON_HOLD | VET (assigned vet only) | A reason is provided (e.g. waiting for test results) |
| ON_HOLD → IN_PROGRESS | VET (assigned vet only) | — |
| IN_PROGRESS → READY | VET (assigned vet only) | Diagnosis is not empty |
| READY → PAID | ADMIN | Balance is exactly zero |
| PAID → CLOSED | ADMIN | — |
| BOOKED / CHECKED_IN → CANCELLED | ADMIN | A cancellation reason is provided |
| Any rollback to a previous state | ADMIN only | A reason is provided; an audit log entry is written |

`CLOSED` and `CANCELLED` are terminal: no transition leaves them, including rollbacks.

## 5. Business rules

1. All transition rules and guards live in **one dedicated state machine component**, documented edge by edge. No status checks scattered across controllers or services.
2. Any transition not listed in the table above is rejected.
3. **Total** = sum of (quantity × unit price) over all line items. **Balance** = total − sum of payments.
4. A payment amount must be positive and cannot exceed the current balance.
5. Line items and prescriptions can be added or removed only while the appointment is `CHECKED_IN`, `IN_PROGRESS` or `ON_HOLD`.
6. Unit prices are copied into the line item when added; later price list changes do not affect existing appointments.
7. Every status change and every change to the total (adding/removing line items, payments) writes an audit log entry with who did it and when.
8. Owners and pets are **soft-deleted**: they disappear from listings and search, but historical appointments keep referencing them.
9. An owner cannot be soft-deleted while they have a pet with an appointment that is not `CLOSED` or `CANCELLED`.
10. A VET can only read and modify appointments assigned to them.

## 6. Main user flows

1. **Register a client**: ADMIN creates an owner, then adds one or more pets to that owner.
2. **Book a visit**: ADMIN creates an appointment for a pet with a date, time and assigned vet. Status starts as `BOOKED`.
3. **Run a visit**: ADMIN checks the pet in → VET starts the examination, records anamnesis and diagnosis, adds services and medications as line items, writes prescriptions, optionally puts the visit on hold while waiting for results, and marks it `READY`.
4. **Discharge and pay**: ADMIN registers one or more payments until the balance is zero, marks the appointment `PAID`, then `CLOSED`.
5. **Cancel**: ADMIN cancels a booked or checked-in appointment with a reason.
6. **Look up history**: staff search by owner name, phone, pet name or chip number, and open a pet's full appointment history.

## 7. API scope

- CRUD with input validation for owners, pets, employees, services and medications.
- Appointment endpoints: create, read, list with filters (date range, vet, pet, status), add/remove line items and prescriptions, register payments, and one endpoint per state transition (or one transition endpoint receiving the target state).
- Search endpoint by owner full name, phone, pet name or chip number.
- Pet history endpoint: all appointments of a pet with diagnoses and prescriptions.
- Audit log read endpoint (ADMIN only), filterable by entity.
- Authentication endpoint that returns a JWT.

## 8. Technology constraints

- Java 21, Spring Boot, Maven (wrapper included in the repo).
- Spring Web for REST, Spring Data JPA / Hibernate for persistence, Bean Validation for input validation.
- Spring Security with JWT (stateless) and role-based authorization (`ADMIN`, `VET`).
- H2 in-memory database for development and tests; schema designed to be portable to PostgreSQL.
- Database indexes on owner phone, pet chip number and pet name.
- Errors returned in a consistent JSON format with an appropriate HTTP status (400 validation, 401/403 security, 404 not found, 409 invalid state transition or business rule violation).
- Tests with JUnit 5 and Spring Boot Test. The state machine must have unit tests for every allowed and forbidden transition.

## 9. Acceptance criteria

1. `./mvnw verify` builds the project and all tests pass.
2. The application starts and `/actuator/health` returns `UP`.
3. Unauthenticated requests to business endpoints return 401; a VET calling an ADMIN-only endpoint gets 403.
4. Creating an owner or pet with invalid data (e.g. blank name, duplicate phone or chip) returns 400 or 409 with a clear error message.
5. Every allowed transition in section 4 succeeds for the right role; every other transition returns 409 and leaves the status unchanged.
6. Moving an appointment to `PAID` with a non-zero balance returns 409.
7. The appointment total and balance are always consistent with its line items and payments.
8. Each status change and each change to the total creates exactly one audit log entry with the employee and timestamp.
9. A soft-deleted owner or pet does not appear in listings or search, but its past appointments are still returned by the pet history and appointment endpoints.
10. A VET cannot read or modify an appointment assigned to another vet.
11. Search by phone, chip number, owner name or pet name returns the matching active records.

## 10. Out of scope

- Any frontend (web or mobile UI). This project is API only.
- Pet owner accounts, login or self-service features.
- File attachments (photos, scans, test results).
- Medication stock and inventory management.
- Invoicing documents, taxes and integration with payment providers.
- Email or SMS notifications and reminders.
- Vaccination schedules as a separate module (vaccines are recorded as services).
- Employee shifts, schedule availability and double-booking prevention.
- Deployment, containerization and production database setup.
