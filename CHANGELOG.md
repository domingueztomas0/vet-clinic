# Changelog

All notable changes to the Vet Clinic API are documented in this file. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [0.1.0] - 2026-12-24

### Added

#### Foundations
- Consistent JSON error format (`timestamp`, `status`, `error`, `message`, `path`, `details`) with 400, 401, 403, 404 and 409 mappings, and a health endpoint at `/actuator/health` (INC-01).
- Page-size cap of 100 and a stable page JSON shape (`content` plus `page` with size, number, total elements and total pages) on every list endpoint (INC-04, INC-10a).

#### Authentication and roles
- Login with username and password that returns a signed JWT with an expiry and the user's role (INC-02).
- ADMIN and VET roles enforced on every endpoint, with JSON 401 and 403 responses, and a default ADMIN created at first start when no employee exists (INC-02).
- Employee management for ADMIN: create, read, list with role and active filters, update, and deactivation that keeps history and blocks login (INC-03).

#### Owners and pets
- Owner records with a unique phone number, validation, and soft deletion that hides the owner from lists but keeps appointment history (INC-04).
- Pet records belonging to owners, with an optional unique chip number, indexes on name and chip, and soft deletion (INC-05).
- An owner with a pet that has an open appointment cannot be soft-deleted (INC-14).

#### Catalog
- Price lists of services and medications with unique codes and SKUs, ADMIN-only writes, and a 409 when deleting an item that a line item or prescription still references (INC-06, INC-12).

#### Search
- One search endpoint that finds active owners and pets by owner name, phone, pet name or chip number, grouped by pets and owners (INC-07).

#### Appointments and state machine
- Appointment booking by ADMIN with listing filters by date range, vet, pet and status, and per-vet access control so a VET sees only their own appointments (INC-09).
- Clinical notes (anamnesis, diagnosis, examination notes) editable only by the assigned VET while the visit is in an editable status (INC-09, INC-10).
- Appointment lifecycle BOOKED, CHECKED_IN, IN_PROGRESS, ON_HOLD, READY, PAID, CLOSED and CANCELLED, with every transition rule and guard defined in one state machine component and unit tested for all status pairs (INC-10).
- Transition endpoint with role checks, required reasons for hold, cancellation and rollback, and ADMIN rollbacks that write an audit entry (INC-11).
- Optimistic locking on appointments, so concurrent changes get a clear 409 instead of overwriting each other (INC-11, INC-12, INC-13).

#### Line items and payments
- Line items for services and medications with the price copied at the time of adding, and prescriptions, both added by the assigned VET only (INC-12).
- Derived appointment total and balance that stay consistent as items are added and removed (INC-12).
- Payments registered by ADMIN while the visit is READY, limited to the outstanding balance, and the rule that a visit can move to PAID only when the balance is zero (INC-13).

#### Audit log
- Append-only audit log of status changes, rollbacks, line-item additions and removals, and payments, written in the same transaction as the change, readable by ADMIN with filters and newest-first paging (INC-08, INC-11, INC-12, INC-13).

#### History
- Pet history endpoint that lists all of a pet's appointments with diagnosis, line items and prescriptions, and still works for soft-deleted pets and owners (INC-14).

### Changed
- List endpoints now reject sort properties that are not on a per-endpoint allow-list, including nested ones such as `owner.password` (INC-10a).
- The clinical-notes endpoint checks in the order not found, forbidden, empty body, then status not editable (INC-10).
- Test suite hardened against shared-database assumptions, and extended with end-to-end flows, an endpoint-by-role authorization sweep, a per-vet isolation sweep and a query-count guard against N+1 loading (INC-15).

### Fixed
- An unknown `?sort=` property on any list endpoint returned a 500 and now returns a 400 that names the property (INC-10a).

### Security
- Passwords are stored as BCrypt hashes, and no response ever contains a password or hash (INC-02, INC-03, INC-15).
- Login now runs exactly one password check for every attempt, so response time does not reveal whether a username exists (INC-16).
- With the `prod` profile active, startup fails if the JWT secret or the default admin password still has its committed development value (INC-16).
- The last active ADMIN cannot be demoted or deactivated, and an ADMIN cannot change their own role (INC-16).

## Known limitations

- The JWT secret and the default admin password (`admin` / `admin123`) are committed development defaults. The startup check applies only when the `prod` profile is active, and it does not fail if the packaged default key is ever removed from `application.properties` (INC-02, INC-16).
- Two admins demoting or deactivating each other at the same moment can both pass the last-admin check, because no lock protects it (INC-16).
- Soft-deleting an owner and creating an appointment for that owner's pet at the same moment is not protected by a lock, so the owner could end up deleted with an open appointment (INC-14).
- Search results are capped at 50 pets and 50 owners per request, with no truncation flag or paging (INC-07).
- The `sort` parameter on the audit log is accepted but has no visible effect, because the log is always newest first (INC-08, INC-10a).
- Payments are never deleted or refunded. After a rollback and a line-item removal the balance can be negative, which blocks further payments and the move to PAID until the total is raised again (INC-13).
- Payment dates use the UTC clock, so an evening payment in the clinic's local time zone (UTC-3) can carry the next day's date (INC-13).
- Soft-deleting a pet is not blocked by open appointments, and appointments keep working after it (INC-14).
