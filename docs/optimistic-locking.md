# Web optimistic locking

## Purpose and scope

Protect mutable web records from overlapping database transactions silently overwriting one another. The feature covers JPA-backed customers, classrooms, and staff accounts. The console remains JDBC-backed and does not participate in this JPA concurrency mechanism.

## Design

Each mutable web entity has a Hibernate `@Version` field:

- `CustomerEntity`
- `ClassroomEntity`
- `StaffAccountEntity`

Hibernate includes the version observed at read time in updates and increments it after a successful write. If another transaction has already changed the row, the update affects no row and Hibernate raises an optimistic-lock failure. This does not hold a database lock while a user edits a form.

`JpaCustomerRepository` and `JpaClassroomRepository` translate optimistic-lock failures to `ConcurrentUpdateException`. Staff-account lifecycle writes are flushed inside `AccountManagementService` so the failure is translated before session changes are made. `ApiExceptionAdvice` maps the exception to HTTP `409 Conflict` with a safe reload-and-retry message.

The current API payloads do not include a version token. Protection applies when database transactions overlap; adding request-level stale-form detection (for example, an ETag/`If-Match` contract) would be a separate API feature.

## Database migration and rollout

Migration `V5__optimistic_locking.sql` adds a non-null `BIGINT version` column with `DEFAULT 0` to `classrooms`, `customers`, and `staff_accounts`. Existing rows begin at version zero. The migration runner applies V5 before Hibernate validates the schema; Hibernate remains validation-only and does not create or alter columns.

Deployments must apply V5 before starting a binary that maps these version fields. As with other migrations, do not edit V5 after it has been applied; add a new migration for future schema changes.

## Verification

`JpaOptimisticLockIntegrationTest` uses two independent entity managers and PostgreSQL transactions to prove that a stale customer, classroom, or staff-account write is rejected. Repository and API tests verify translation to HTTP 409.
