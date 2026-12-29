# Requirement gaps

Assessment date: 2026-11-30. Sources: [project requirements](PROJECT_REQUIREMENTS.md), [scenario](PROJECT_SCENARIO.md), current application code, and the local Maven verification result.

All 11 scenario features have source implementations connected to the console. The High and Medium course improvements, GAP-01 through GAP-04, have been implemented. The latest verification result is recorded below; deferred observations remain visible for transparency.

## Course improvement priorities

| ID | Requirement or expectation | Current gap and evidence | Impact | Acceptance criteria |
| --- | --- | --- | --- | --- |
| GAP-01 — complete | Verify SQL/JDBC behavior and meet the implementation plan's 90% line-coverage target | `bash scripts/verify-db.sh` ran a clean PostgreSQL 17 verification on 2026-11-30: overall coverage 90.17%. See [runner](scripts/verify-db.sh) and [test database configuration](docker-compose.test.yml). | Database behavior is now verified locally, and the 90% gate passes. The earlier 43% result excluded integration tests. | Met: the previously skipped integration tests ran successfully, and the unchanged 90% threshold passed. No additional tests or application changes were needed. |
| GAP-02 — complete | Demonstrate collections, streams, and lambdas for filtering/sorting upcoming bookings where appropriate | [BookingScheduleService](src/main/java/com/classroombooking/application/booking/BookingScheduleService.java) uses a stream predicate for the inclusive cutoff and sorts by start instant and UUID text. SQL selects the requested classroom/customer scope before rows are returned. | The requested Java skills are visible in the production schedule flow. | Scope selection, mixed offsets, deterministic ties, empty results, and the database cutoff boundary are covered by service/integration tests. |
| GAP-03 — complete | Provide a UML class diagram reflecting the implementation | [Detailed UML](docs/uml-design.md) and [architecture](docs/architecture.md) now show the sealed customer interface, equipment records, `OffsetDateTime`, separate schedule service/read port, and actual method signatures. Obsolete database-selection questions and unsupported schema fields were removed. | The diagrams explain the code used in the course demonstration. | Domain/service diagrams and booking/schedule flows match the implementation. |
| GAP-04 — complete | Avoid unused methods and unnecessary code | [JdbcBookingRepository](src/main/java/com/classroombooking/infrastructure/persistence/JdbcBookingRepository.java) implements the separate booking and schedule ports using one shared helper for all-upcoming and scoped queries. Scope values are bound in SQL; duplicate repository/mapping logic is removed. | Shared query/mapping logic reduces maintenance while services own selection and ordering. | All three schedule views use the same query path through the service. |

Classroom/customer requests select their scope in SQL, keeping unrelated bookings out of application memory. Streams retain the inclusive cutoff check and sorting. The full-system view remains complete; no new booking horizon or pagination policy is imposed.

## Outside the active course plan

A broader review of class-purpose comments (previously GAP-05) is deferred as a Low priority improvement. Some classes lack these comments, so the original documentation expectation is still only partially met. Add useful comments when touching code, without expanding this focused plan.

### Demonstration inventory

The [seed inventory](src/main/resources/db/seed.sql) contains 20 demonstration classrooms and two equipment types. This is suitable for a clearly labeled course demonstration. Verified facility data would be needed for real deployment, which is outside this plan. The scenario does not explicitly require enforcing a fixed total of 20 records.

## Implemented requirements

Customer registration, classroom CRUD, availability search, customer/user-linked booking creation, optional comments, overlap prevention, all three upcoming schedule views, SQL/JDBC persistence, and console interaction are implemented. Repository interfaces, customer polymorphism, immutable domain records, exception handling, and JDBC resource management are present. Git history contains focused commits and feature-branch merges into `main`.

This assessment does not automatically mark the original submission checklist complete. Deferred observations and the course submission still need the normal final review.

## Verification

Latest clean PostgreSQL verification on 2026-11-30: **90.59% overall coverage**. The 90% gate remains unchanged. GAP-01 through GAP-04 are complete.

Run `bash scripts/verify-db.sh` for a clean build with all PostgreSQL integration tests and the unchanged 90% coverage gate. Service tests cover stream processing; database tests exercise persisted schedule scope, ordering, and inclusive/exclusive cutoff boundaries.

See [IMPROVEMENTS.md](IMPROVEMENTS.md) for test commands and priorities. Cancellation, rescheduling, recurrence, authentication, customer editing/deletion through the console, and equipment-catalog editing are outside the supplied requirements; they are not missing required features.
