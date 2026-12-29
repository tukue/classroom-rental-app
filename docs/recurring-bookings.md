# Recurring bookings

A series groups up to 366 reservations under a stored daily, weekly or monthly rule.
Each occurrence remains a normal booking with the existing conflict constraint, optimistic
version, operator attribution and audit history. Console JDBC adapters remain unchanged.

## API

Staff and admins may use these session-authenticated endpoints; writes require CSRF:

- `POST /api/booking-series`: `{ "booking": <existing create-booking payload>, "recurrence": { "frequency": "WEEKLY", "count": 12, "timeZone": "Europe/Stockholm" } }`.
  Returns 201 with `id`, `recurrence`, and ordered `bookingIds`.
- `GET /api/booking-series/{id}` returns the rule and occurrence IDs, including cancelled occurrences.
- `POST /api/booking-series/{id}/cancel-future`: `{ "from": "2027-01-04T09:00:00+01:00" }`.
  Cancels active occurrences starting at or after the inclusive cutoff and returns `cancelled`.
  The cutoff must not be in the past. Repeating the operation returns zero if nothing remains.
- Cancel one occurrence using the existing `POST /api/bookings/{bookingId}/cancel` with its current `version`.
  Existing booking retrieval and history endpoints provide current status and audit snapshots.

Rules include the first supplied booking in the count. Calendar steps preserve local start time
in the named zone; duration is elapsed time. Monthly rules skip invalid dates (January 31
continues March 31). DST gaps reject the entire request; ambiguous times prefer the initial
offset when valid, otherwise the first valid offset. Occurrences may touch but must not overlap.
Expansion has a defensive calendar-step limit: twice the occurrence count for monthly
rules, and the occurrence count for daily and weekly rules. A valid day of the month
exists in at least one of every two consecutive months, so this bound allows all
supported monthly series while preventing indefinite iteration if that invariant changes.

## Persistence and transactions

Migration V7 adds immutable series metadata and ordered occurrence links with foreign keys
and unique membership. Apply through the existing migration runner before Hibernate validation.
No existing bookings require backfill. Deploy the application and migration together.

The Spring application service transaction encloses all booking creation calls, identity inserts,
audit triggers, and series membership writes. Each booking uses the existing classroom write lock
and active-booking exclusion constraint. A conflict at any position rolls everything back and
returns 409. Concurrent series and single bookings share these safeguards.

Future cancellation is a single transaction using the existing lifecycle repository, version checks,
and audit snapshots. A concurrent occurrence change can return 409 and rolls back all cancellations;
reload and retry. The selection uses current occurrence times, including individually rescheduled
occurrences. Past or already cancelled bookings are preserved. No new mutable entity is introduced.

## Verification

Recurrence tests cover DST, month ends, leap years, bounds and overlapping occurrences.
Timeout-protected regressions cover January 31 with one occurrence and a monthly
series that skips February within a two-month span. Leap-year expansion spans one
month; maximum occurrence counts are checked through validation without expanding
long series.
Authorization tests cover all series routes, roles and CSRF. PostgreSQL tests verify rollback,
identity/history atomicity, cancellation, membership, and concurrent conflict handling.
Run `bash scripts/verify-db.sh`, `node scripts/test-web-booking.cjs`, and
`bash scripts/verify-web-ui.sh`; Maven verify enforces 92% line coverage.

Verification on 2026-12-29: `bash scripts/verify-db.sh` passed with 93.24% overall line coverage,
including the defensive monthly expansion guard and its regression tests.
`node scripts/test-web-booking.cjs` passed. The isolated browser workflow
also passed all scenarios using the installed Playwright Chromium via `WEB_BROWSER_BIN`.
The initial browser attempt was blocked by missing NSS/NSPR libraries; downloading
`libnspr4` and `libnss3`, extracting them under `/tmp`, and setting `LD_LIBRARY_PATH`
resolved the environment dependency without changing system packages or repository code.
