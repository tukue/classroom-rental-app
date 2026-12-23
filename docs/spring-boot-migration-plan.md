# Gradual Spring Boot web application plan

Baseline reviewed: 2026-12-07. Start from the current working tree, including uncommitted web changes. This plan extends the original [feature implementation plan](implementation-plan.md).

Application database: **managed Neon PostgreSQL**, selected by the private `JDBC_URL`. Normal Spring Boot startup imports `.env`; operating-system settings override it. Verification uses isolated test databases.

## Current implementation

The project already has a working web application structure. Continue improving it incrementally while keeping the console available through the same application services.

| Area | Implemented baseline | Remaining work |
| --- | --- | --- |
| Boot application | `ClassroomBookingWebApplication`, web dependency, `WebBeans`, configurable HTTP port | Improve configuration and operational readiness |
| REST endpoints | Customer registration/listing, classroom CRUD, equipment listing, room search, booking creation, upcoming schedules | Validation and typed response contracts completed in phases 2–3 |
| Browser interface | Static HTML/CSS/JavaScript with Customers, Classrooms, Book a room, and Schedule tabs; phase 3 browser flows verified | Access control and operational deployment in later phases |
| Business rules | Shared domain records and application services validate room requirements, time ranges, customer selection, and availability | Preserve rules across both entry points |
| Persistence | Hibernate/JPA repositories for all web application data, including staff accounts; PostgreSQL JDBC repositories remain available to the console | HikariCP pooling and versioned JDBC migrations remain authoritative; validate upgrade rehearsals |
| Errors | Advice returns JSON errors for domain failures and HTTP 409 for booking conflicts | Normalize malformed-body and parameter errors; hide internal persistence details |
| Tests | Domain, service, console, JDBC integration tests and repository-mocked `WebApiTest` | Exercise HTTP-to-database behavior and browser flows |
| Build | Java 25, Maven, Spring Boot plugin with a separate web artifact | Verify launch/package commands and CI coverage for both entry points |

Phases **1–3 are complete and verified**. Latest full verification (2026-12-07): `bash scripts/verify-db.sh` passed against isolated PostgreSQL with 192 tests run, 191 passed, 1 intentionally skipped connection test, and 92.03% line coverage. All 62 MockMvc tests, 21 frontend checks, and the real Chromium workflow checks passed. The managed JDBC connection also passed a separate server-enforced read-only test.

## Phase 1 — Confirm and stabilize the existing baseline

Status: **complete and verified (2026-12-07)**.

Verification evidence: console startup and workflows passed the unit/PostgreSQL integration suite; the packaged web app started against isolated PostgreSQL and passed the browser walkthrough across all four tabs. Packaging and the 90% coverage gate passed. README launch instructions now use `mvn exec:java` for the console and the executable `web` JAR for Spring Boot.

- [x] Review the existing uncommitted changes before making a baseline commit.
- [x] Run the existing tests and isolated PostgreSQL verification script.
- [x] Start the web app with a isolated database and smoke-test each existing endpoint and UI tab.
- [x] Verify both entry points and packaged launch instructions; correct any unsupported console JAR command.
- [x] Record reproducible commands and actual results in the README.

**Done when:** the console and web app start, existing workflows pass, the isolated database suite passes, and full verification meets the existing 90% line coverage threshold.

## Phase 2 — Complete API input validation and error handling

Status: **complete and verified (2026-12-07)**.

- [x] Finish Bean Validation on customer, classroom, and booking request DTOs and apply `@Valid` consistently on POST/PUT bodies.
- [x] Require names, valid customer/booking-user emails, booking IDs and timestamps, positive classroom capacity, and nonblank equipment list elements. Validate customer type without losing currently supported case handling.
- [x] Keep equipment and comments optional. Preserve the existing booking convention that omitted or zero `minCapacity` means 1, unless deliberately changing and documenting the API contract; reject negative values.
- [x] Return the existing `{"error":"..."}` shape for malformed JSON, invalid UUIDs/timestamps, incorrect parameter types, missing required parameters, and DTO violations. Aggregate multiple validation messages deterministically.
- [x] Retain domain/service checks for time ordering, registered customers/equipment, room suitability, and availability so console behavior remains protected.
- [x] Return safe persistence errors to clients and log diagnostic details on the server. Keep booking conflicts as HTTP 409.
- [x] Add MockMvc cases for absent/null fields, blank values, invalid emails, equipment elements, malformed bodies, query/path conversion errors, invalid ranges, and valid optional-field defaults. Assert rejected input does not trigger persistence writes.

**Done when:** invalid requests consistently return JSON HTTP 400, valid requests retain their behavior, booking conflicts return 409, and relevant web/domain/console regression tests pass. Do not mark this phase complete based only on annotations being present.

## Phase 3 — Stabilize API responses and browser workflows

Status: **complete and verified (2026-12-07)**. Customer/classroom numbers are UI list numbers; UUIDs stay internal. Permanent reference numbers would be a separate database change. Existing catalog entries are discoverable in the equipment inputs; adding catalog entries through the UI is a future feature. Depends on phase 2.

- [x] Replace controller response maps with explicit response DTOs, retaining field names and status codes consumed by the UI.
- [x] Define how missing classroom resources and deletion of booked classrooms are reported, then implement and test the agreed HTTP behavior.
- [x] Keep the existing static frontend; extract JavaScript/styles into separate assets when it improves maintainability.
- [x] Verify customer registration, classroom management, search → selection → booking, and each schedule scope in the browser.
- [x] Add loading/empty/error states, retain form values after failures, and prevent accidental repeated submissions.
- [x] Display booking times consistently in `Europe/Stockholm`; send offset-bearing API timestamps and handle daylight-saving transitions explicitly.
- [x] Check labels, keyboard navigation, focus after errors, and narrow-screen layout.

Implementation evidence (2026-12-07):

- Controllers return explicit response records with the existing JSON fields. Missing classroom mutations return 404; booked-classroom deletion returns 409.
- Static HTML, JavaScript, and CSS are separate assets. Customers can register during a booking and return to it; classrooms can be created, edited, deleted, or selected for booking. Confirmations and schedules display human-readable labels without UUIDs.
- All booking input/display uses Europe/Stockholm, with skipped/repeated daylight-saving times rejected. Loading/error/empty states, focused errors, submission guards, labelled controls, and mobile table scrolling are implemented.
- Normal web startup imports the managed Neon JDBC settings from the private `.env` through Spring configuration. The managed launcher and Windows wrapper remain available; missing required settings stop startup instead of selecting a local database. The configured connection passed the server-enforced read-only connection test; regression/browser fixtures remained in isolated databases.
- `bash scripts/verify-db.sh`: 192 tests run, 191 passed, 1 connection test skipped; 92.03% line coverage; package and coverage gate passed.
- `node scripts/test-web-booking.cjs`: 21 checks passed. `bash scripts/verify-web-ui.sh`: real Chromium walkthrough passed against isolated PostgreSQL, including keyboard navigation and form submission, empty schedules, registration during booking, inventory CRUD, equipment selection/search, conflict recovery, numbered confirmation without UUIDs, all schedule scopes, reload persistence, booked-room deletion feedback, timezone conversion, labels, and narrow-screen layout.

**Done when:** all current features work through the browser, a booking survives reload, conflicts are understandable, and UI/API contract checks pass.

## Phase 4 — Adapt database configuration for the web runtime

Status: **complete and verified (2026-12-08)**. The web runtime uses a bounded HikariCP pool and a lightweight, versioned JDBC migration runner; Flyway is not used.

- [x] Introduce Spring-managed HikariCP datasource configuration for the web app, adapting the existing `ConnectionFactory` port so JDBC repositories remain reusable. Pool size and timeouts are configurable with `DB_POOL_*` environment variables.
- [x] Keep repository SQL and transaction ownership intact during the connection change. No second transaction mechanism was added around manual booking transactions.
- [x] Separate development, test, and deployment settings; retain environment-based secrets and document compatibility with current launch scripts.
- [x] Add versioned JDBC migrations with applied-version checksums and baseline existing databases at V1. Clean databases run V1; complete legacy schemas are baselined without replaying table creation; partial schemas and databases with a newer version fail startup.
- [x] Make demonstration seeding opt-in for development/test. Web startup defaults to no seed; the browser runner opts in for its containerized PostgreSQL test database. Console startup retains its existing demonstration seed.
- [x] Verify clean schema setup and repeatable initialization against containerized PostgreSQL. Repository tests verify JDBC resources are closed; pool bounds/timeouts are configurable.

Verification evidence: `mvn --batch-mode --no-transfer-progress -Ddb.integration=true clean verify` passed against a containerized PostgreSQL 17 test database: 202 tests run, 201 passed, 1 opt-in connection test skipped; coverage passed. Migration integration tests cover clean setup, legacy-schema baseline with existing data preserved, checksum validation, incomplete-schema rejection, and rejection of a database version newer than the app. The browser runner explicitly opts into demonstration data; normal web startup does not seed it.

**Done when:** a clean database initializes, existing data survives baseline/upgrade setup, the web connection pool is bounded/configurable, demo seeding is controlled, and console/JDBC tests pass.

## Phase 5 — Verify the complete web application

Depends on phase 4; add relevant tests throughout earlier phases too.

- [x] Add real HTTP integration tests with production services/repositories and containerized PostgreSQL.
- [x] Cover registration → search → booking → schedule, persistence after a fresh web application context starts, customer email uniqueness, and classroom updates/deletion constraints.
- [x] Submit overlapping bookings concurrently: one succeeds and one conflicts, with no orphan booking-user row. Verify adjacent bookings can both succeed.
- [x] Wire the Chromium browser workflow for the main booking flow and validation recovery into CI; seed fixtures only in its containerized test database.
- [x] Extend CI to run the full containerized PostgreSQL Maven verification, frontend behavior checks, and Chromium browser workflow; `verify` enforces coverage from a clean build.

Status: implementation and containerized PostgreSQL verification complete (2026-12-08). CI is configured to run the full browser workflow; its first GitHub Actions run is the final clean-checkout confirmation.

Verification evidence: `mvn --batch-mode --no-transfer-progress -Ddb.integration=true clean verify` passed against a containerized PostgreSQL 17 test database: 202 tests run, 201 passed, 1 opt-in connection test skipped; coverage check passed. The 21 Node frontend behavior checks passed. The GitHub workflow installs Chromium with its runtime dependencies and invokes `scripts/verify-web-ui.sh` against a containerized test database; the first hosted browser run remains pending.

**Done when:** a clean checkout passes the documented CI checks and the critical browser and database workflows are reproducible.

## Follow-up — Move web persistence to Hibernate

Status: implemented and verified against isolated PostgreSQL. Hibernate entities map the existing PostgreSQL schema, and web repository adapters implement the existing domain repository ports, including staff-account persistence. The console remains on JDBC. SQL migrations remain authoritative, and Hibernate is configured to validate rather than create, update, or drop the schema.

- [x] Implement Hibernate adapters for customer, classroom, equipment, booking-contact, booking, availability, and schedule repository operations.
- [x] Preserve transactional booking writes, overlap handling, and operator attribution while keeping SQL migrations responsible for schema changes.
- [x] Serialize booking-contact creation by email across transactions and test concurrent requests for different rooms that share a new contact email.
- [x] Move staff-account persistence, admin bootstrap, and last-enabled-admin checks onto the JPA transaction manager while preserving transaction-scoped advisory locks.
- [x] Add Hibernate `@Version` to mutable web records and return HTTP 409 for overlapping stale writes.
- [x] Verify Hibernate mappings and an HQL query against the configured Neon database inside a PostgreSQL server-enforced read-only transaction, without invoking startup migrations or demo seeding.

Verification evidence: the isolated PostgreSQL 17 integration suite and Maven JaCoCo coverage gate passed. Web database integration coverage exercised Hibernate schema validation, account lifecycle operations, booking workflows, and application restart persistence. The opt-in Neon read-only probe was not part of these runs.

See [web optimistic locking](optimistic-locking.md) for the version-column migration, conflict handling, transaction behavior, and PostgreSQL concurrency verification.

## Future feature — Add equipment through the web UI

Status: planned; outside the completed phase 3 scope.

Equipment types are database records rather than enum constants. The future implementation should allow a user to add another type through the app without editing Java code or SQL seed files. A proposed `POST /api/equipment` operation would create one validated catalog entry; it is not an implemented endpoint today. Adding an entry and assigning it to a classroom are separate actions.

- Add an **Add equipment** form to the Classrooms area so users can extend the catalog without editing SQL seed files.
- Validate and normalize equipment names, reject duplicates with a clear message, and persist accepted entries through an application service and JDBC repository.
- Refresh the classroom and booking equipment suggestions after saving. Preserve the entered name on failure and prevent repeated submissions.
- Cover registration, validation, duplicate handling, persistence, and refreshed suggestions with API, database, and browser tests; keep the existing 90% coverage gate.

Do not add specific equipment to the default catalog as part of this task. Users choose the catalog entries they need.

## Separate pre-deployment task — TypeScript frontend migration

Status: deferred at the user's request; complete this as a separate focused change before deployment. Phase 3 continues to use the verified JavaScript frontend. A partial TypeScript draft is preserved outside the repository; it is not part of the current application build.

Scope and acceptance:

1. Move browser application logic from `src/main/resources/static/app.js` into TypeScript source under `src/main/frontend`, retaining the current HTML/CSS and UI behavior.
2. Define request/response, booking-state, directory-number, and DOM element types. Enable strict null and indexed-access checks; retain runtime/server validation.
3. Pin TypeScript with `package.json` and a lockfile. Compile into generated Maven resources so Spring Boot still serves `/app.js`; keep generated JavaScript out of source control.
4. Integrate dependency installation, type checking, and asset compilation into Maven, CI, and normal web startup on Windows/Linux. Check compatibility with the chosen compiler's supported options.
5. Run the existing 21 frontend checks against the compiled output and the complete isolated browser walkthrough, including numbered confirmation, schedule scopes, equipment selection, Stockholm/DST handling, keyboard navigation, and registration during booking.
6. Run a clean Maven verification against isolated PostgreSQL and retain greater than 90% line coverage. Confirm the packaged web JAR contains compiled assets. Regression tests must not write to the managed training database.

**Done when:** strict type checking, frontend tests, browser tests, clean packaging, and the coverage gate all pass, with deployment still a separate action.

## Phase 6 — Prepare deployment and access control

Depends on phase 5 and completion of the separate TypeScript migration task. Confirm the deployment audience before choosing authentication.

- For shared use, define staff/administrator roles, introduce authentication and authorization, and test protected operations. Choose CSRF handling to match the authentication mechanism.
- Add a minimal health/readiness endpoint, structured server logs, and safe client-facing failures.
- Document the packaged startup command, environment settings, TLS/reverse-proxy arrangement, and database migration procedure.
- Prepare backup/restore and application rollback instructions; identify schema changes that prevent rolling back only the application.
- Rehearse deployment and recovery in a staging environment before requesting a live release.

**Done when:** staging smoke tests, applicable access-control checks, and recovery rehearsal pass. Live publication remains a separate release action.

## Delivery approach

Use one focused change at a time: baseline verification → validation → error responses → response DTOs → UI improvements → datasource → migrations → Hibernate web persistence → integration/CI → deployment preparation. Keep each change reviewable and run checks appropriate to its scope; run the full isolated verification before merging a completed phase. Record evidence and remaining work before advancing a phase's status.

Continue with Maven, Hibernate/JPA for web persistence, JDBC for the console, the existing service boundaries, and the static frontend. Switching to Gradle, a JavaScript framework, or removing the console would be separate scope decisions. Cancellation, rescheduling, recurrence, and other new booking features can follow after the existing web workflows are stable.
