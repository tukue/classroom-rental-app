# Equipment catalog management

Previously, catalog types could only be introduced through database changes. Administrators
can now register a type from the Classrooms tab, assign it to classrooms, and make it
available for staff room searches. Catalog registration does not automatically equip rooms.

## API and validation

`POST /api/equipment` accepts `{ "name": "Video conferencing" }` and returns HTTP 201
with `{ "id": "<uuid>", "name": "VIDEO CONFERENCING" }`. Creation requires an ADMIN
session and a CSRF token. Staff and admins continue to read `GET /api/equipment`.

Names are stripped of surrounding whitespace and uppercased using `Locale.ROOT`, matching
existing room-requirement lookup. The normalized name must be nonblank and at most 100
characters. Commas and control characters are rejected because equipment selection uses
comma-separated names. Invalid input returns 400, an existing normalized name returns 409,
and unexpected persistence failures return a safe 500 response with server-side diagnostics.

## Persistence and concurrency

The existing `equipment` table and unique-name constraint remain authoritative. No migration,
seed changes, or backfill is required. Existing mixed-case catalog entries retain their IDs,
names and classroom assignments. Duplicate checks normalize legacy names with the same Java
rules used for new names, including Unicode case conversion.

The web service depends on `EquipmentCatalogRepository`. Its JPA adapter takes a shared
catalog-creation PostgreSQL advisory lock for the transaction, checks existing names, then
persists and flushes the entry before committing. Concurrent requests for case variants have
one winner; the other returns 409. The database unique constraint remains a final safeguard
for exact duplicates. The lock protects application catalog creation; external database
writers must coordinate separately. Console equipment reads retain their JDBC adapter.

## Browser workflow

The administrator-only form prevents repeated submissions and preserves the entered name on
failure. A successful response updates the local suggestions immediately and reloads the
catalog for both classroom and booking inputs, preserving other entered form values.
Opening the Classrooms or Book a room tab also refreshes the catalog so staff can
discover types added by another administrator. Stale
catalog requests cannot overwrite newer suggestions. If refresh fails after creation, the
entry remains saved and selectable, and the UI offers a catalog reload rather than prompting
another creation attempt. Names are rendered as text or escaped datalist options.

## Verification

Service and API tests cover validation, normalization, error mapping, roles and CSRF.
Isolated PostgreSQL tests cover persistence, legacy-name duplicates, concurrent creation,
constraint failures, rollback, console reads, classroom assignment and room search.
Frontend and Chromium checks cover creation, duplicate recovery, suggestions and staff access.
Run `bash scripts/verify-db.sh`, `node scripts/test-web-booking.cjs`, and
`bash scripts/verify-web-ui.sh`; Maven verify enforces the existing coverage gate.
