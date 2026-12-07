# Gradual Spring Boot web application plan

Baseline reviewed: 2026-12-07. Start from the current working tree, including uncommitted web changes. This plan extends the original [feature implementation plan](implementation-plan.md).

## Current implementation

The project already has a working web application structure. Continue improving it incrementally while keeping the console available through the same application services.

| Area | Implemented baseline | Remaining work |
| --- | --- | --- |
| Boot application | `ClassroomBookingWebApplication`, web dependency, `WebBeans`, configurable HTTP port | Improve configuration and operational readiness |
| REST endpoints | Customer registration/listing, classroom CRUD, equipment listing, room search, booking creation, upcoming schedules | Complete input validation and define stable response contracts |
| Browser interface | Static `index.html` with Customers, Classrooms, Search & Book, and Schedule tabs | Verify complete browser workflows, accessibility, and error recovery |
| Business rules | Shared domain records and application services validate room requirements, time ranges, customer selection, and availability | Preserve rules across both entry points |
| Persistence | PostgreSQL JDBC repositories, transactional booking writes, database overlap constraints | Add pooled web connections and controlled schema migrations |
| Errors | Advice returns JSON errors for domain failures and HTTP 409 for booking conflicts | Normalize malformed-body and parameter errors; hide internal persistence details |
| Tests | Domain, service, console, JDBC integration tests and repository-mocked `WebApiTest` | Exercise HTTP-to-database behavior and browser flows |
| Build | Java 25, Maven, Spring Boot plugin with a separate web artifact | Verify launch/package commands and CI coverage for both entry points |

Phase 2 validation is implemented and verified. On 2026-12-07, `bash scripts/verify-db.sh` completed successfully against disposable PostgreSQL: 167 tests run, 166 passed, 1 intentionally skipped connection test, and 91.59% line coverage. All 58 MockMvc web tests passed and both artifacts packaged. Browser workflow and startup acceptance checks in phase 1 remain separate from this automated verification.

## Phase 1 — Confirm and stabilize the existing baseline

Status: web foundation implemented; acceptance verification remains.

- Review the existing uncommitted changes before making a baseline commit.
- Run the existing tests and isolated PostgreSQL verification script.
- Start the web app with a disposable database and smoke-test each existing endpoint and UI tab.
- Verify both entry points and packaged launch instructions; correct any unsupported console JAR command.
- Record reproducible commands and actual results in the README.

**Done when:** the console and web app start, existing workflows pass, the isolated database suite passes, and full verification meets the existing 90% line coverage threshold.

## Phase 2 — Complete API input validation and error handling

Status: implemented and verified (2026-12-07).

- Finish Bean Validation on customer, classroom, and booking request DTOs and apply `@Valid` consistently on POST/PUT bodies.
- Require names, valid customer/booking-user emails, booking IDs and timestamps, positive classroom capacity, and nonblank equipment list elements. Validate customer type without losing currently supported case handling.
- Keep equipment and comments optional. Preserve the existing booking convention that omitted or zero `minCapacity` means 1, unless deliberately changing and documenting the API contract; reject negative values.
- Return the existing `{"error":"..."}` shape for malformed JSON, invalid UUIDs/timestamps, incorrect parameter types, missing required parameters, and DTO violations. Aggregate multiple validation messages deterministically.
- Retain domain/service checks for time ordering, registered customers/equipment, room suitability, and availability so console behavior remains protected.
- Return safe persistence errors to clients and log diagnostic details on the server. Keep booking conflicts as HTTP 409.
- Add MockMvc cases for absent/null fields, blank values, invalid emails, equipment elements, malformed bodies, query/path conversion errors, invalid ranges, and valid optional-field defaults. Assert rejected input does not trigger persistence writes.

**Done when:** invalid requests consistently return JSON HTTP 400, valid requests retain their behavior, booking conflicts return 409, and relevant web/domain/console regression tests pass. Do not mark this phase complete based only on annotations being present.

## Phase 3 — Stabilize API responses and browser workflows

Status: next implementation phase. Depends on phase 2.

- Replace controller response maps with explicit response DTOs, retaining field names and status codes consumed by the UI.
- Define how missing classroom resources and deletion of booked classrooms are reported, then implement and test the agreed HTTP behavior.
- Keep the existing static frontend; extract JavaScript/styles into separate assets when it improves maintainability.
- Verify customer registration, classroom management, search → selection → booking, and each schedule scope in the browser.
- Add loading/empty/error states, retain form values after failures, and prevent accidental repeated submissions.
- Display booking times consistently in `Europe/Stockholm`; send offset-bearing API timestamps and handle daylight-saving transitions explicitly.
- Check labels, keyboard navigation, focus after errors, and narrow-screen layout.

**Done when:** all current features work through the browser, a booking survives reload, conflicts are understandable, and UI/API contract checks pass.

## Phase 4 — Adapt database configuration for the web runtime

Depends on phase 3. Deliver connection management and migrations in separate changes.

- Introduce Spring-managed datasource configuration and connection pooling for the web app, adapting the existing `ConnectionFactory` port so JDBC repositories remain reusable.
- Keep repository SQL and transaction ownership intact during the connection change. Do not add a second transaction mechanism around manual booking transactions without an explicit redesign.
- Separate development, test, and deployment settings; retain environment-based secrets and document compatibility with current launch scripts.
- Introduce versioned schema migrations. Define and verify a baseline procedure for existing local/Neon databases before replacing startup initialization.
- Restrict demonstration seeding to an explicit development/test setting.
- Test clean database setup, upgrade of an existing database, startup failure, and connection cleanup. Use only disposable databases for migration rehearsals.

**Done when:** existing data survives an upgrade rehearsal, an empty database initializes correctly, concurrent requests use bounded pooled connections, and console/JDBC tests still pass.

## Phase 5 — Verify the complete web application

Depends on phase 4; add relevant tests throughout earlier phases too.

- Add HTTP integration tests with real services and repositories against isolated PostgreSQL.
- Cover registration → search → booking → schedule, persistence after restart, customer email uniqueness, and classroom updates/deletion constraints.
- Submit overlapping bookings concurrently: verify one succeeds and one conflicts, with no partial booking-user writes. Verify adjacent bookings can both succeed.
- Add a small browser smoke suite for the main booking flow and validation recovery.
- Extend CI to run fast tests and isolated PostgreSQL verification, package the web artifact, and enforce the existing coverage threshold without relying on stale coverage data.

**Done when:** a clean checkout passes the documented CI checks and the critical browser and database workflows are reproducible.

## Phase 6 — Prepare deployment and access control

Depends on phase 5. Confirm the deployment audience before choosing authentication.

- For shared use, define staff/administrator roles, introduce authentication and authorization, and test protected operations. Choose CSRF handling to match the authentication mechanism.
- Add a minimal health/readiness endpoint, structured server logs, and safe client-facing failures.
- Document the packaged startup command, environment settings, TLS/reverse-proxy arrangement, and database migration procedure.
- Prepare backup/restore and application rollback instructions; identify schema changes that prevent rolling back only the application.
- Rehearse deployment and recovery in a staging environment before requesting a live release.

**Done when:** staging smoke tests, applicable access-control checks, and recovery rehearsal pass. Live publication remains a separate release action.

## Delivery approach

Use one focused change at a time: baseline verification → validation → error responses → response DTOs → UI improvements → datasource → migrations → integration/CI → deployment preparation. Keep each change reviewable and run checks appropriate to its scope; run the full isolated verification before merging a completed phase. Record evidence and remaining work before advancing a phase's status.

Continue with Maven, JDBC, the existing service boundaries, and the static frontend. Switching to Gradle, JPA, a JavaScript framework, or removing the console would be separate scope decisions. Cancellation, rescheduling, recurrence, and other new booking features can follow after the existing web workflows are stable.
