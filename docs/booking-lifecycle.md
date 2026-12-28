# Booking cancellation, rescheduling and history

Bookings retain their identifiers, customer, contact, comments and original creating operator.
Staff and administrators can cancel a booking or change its classroom and time. Cancellation
sets `status=CANCELLED`; it never deletes the record. Cancelled bookings cannot be changed.
Rescheduling requires a start at or after the current instant and an end after the start.
This slice does not include notifications, reactivation or frontend controls.

## API

All routes require an authenticated STAFF or ADMIN session. Writes also require CSRF.

- `GET /api/bookings/{id}` returns the current snapshot and revision number.
- `GET /api/bookings/{id}/history` returns snapshots ordered by revision number.
- `POST /api/bookings/{id}/cancel` accepts `{"version":0}`.
- `POST /api/bookings/{id}/reschedule` accepts `version`, `classroomId`, `startsAt`
  and `endsAt` (timestamps with offsets).

Responses contain `booking` (the existing scheduled-booking DTO), `status`, `version`,
`event`, `createdByUsername`, `changedByUsername` and `changedAt`. Use the version from the latest GET in each
write. Missing bookings return 404, invalid requests 400, overlaps, cancelled booking
changes and stale versions 409. Cancelled-state conflicts are distinct from room overlaps.
Identical rescheduling requests return 400. An existing booking missing its current history snapshot
returns a safe 500 error and cannot advance to another revision.

## Persistence and transaction boundaries

Migration V6 adds booking status, optimistic versioning and the latest changing operator.
It replaces the exclusion constraint with one applying only to active bookings. Both
JDBC console queries and JPA web queries exclude cancelled bookings from availability
and upcoming schedules. Identity lookups still return retained cancelled bookings.

The web application service validates requests and delegates each complete write to a
transactional JPA adapter. Rescheduling locks the destination classroom using the same
lock as booking creation, checks for other active overlaps, updates and explicitly flushes.
The partial PostgreSQL exclusion constraint remains the final overlap guard. `@Version`
and the request version prevent concurrent cancellation/rescheduling from overwriting
one another. Moving a booking preserves its contact and customer; room requirements are
not stored on existing bookings, so staff must select a suitable replacement classroom.

PostgreSQL captures a full snapshot on every booking insert/update, including writes
from console JDBC. The trigger runs in the booking transaction: booking changes and
history either both commit or both roll back. The application exposes no history mutation
operations. History intentionally has no foreign keys so that snapshots and operator
names survive administrative maintenance of the original records. Database administrators
retain responsibility for retention and access control of this customer data.

Existing rows receive a `BASELINE` snapshot during migration, with migration time as
`changedAt` and no invented changing operator. Earlier changes and creation timestamps
cannot be recovered. New bookings receive `CREATED`; subsequent changes receive
`RESCHEDULED` or `CANCELLED`. The original creating operator remains separate from the
changing operator. Rollout requires migration V6 before Hibernate validates the schema;
older application versions must not run against this newer schema.

## Verification

Service and MockMvc tests cover time validation, revision input, safe errors, authorization
and CSRF. Isolated PostgreSQL tests cover retained records, room release for web and console,
self-overlap, adjacent reservations, blocked overlaps, missing rooms, unchanged identity,
complete history, rollback, the exclusion constraint and concurrent writes.

Run `bash scripts/verify-db.sh`, `node scripts/test-web-booking.cjs` and
`bash scripts/verify-web-ui.sh`. Maven verify enforces the existing 92% line coverage gate.
