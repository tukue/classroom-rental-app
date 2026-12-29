# Classroom Rental App

A Java 25 application for managing classroom availability and bookings for a facility with 20 training rooms, offered both as a console program and as a Spring Boot web app with a REST API and a single-page frontend. Customers may be companies or individuals. The system is designed to validate classroom capacity, equipment, accessibility, and booking conflicts, and persist data in PostgreSQL through JDBC.

Both front ends share the same application services, domain model, and JDBC repositories:

- **Console** (`Main`): the original menu-driven workflow with customer registration and listing, classroom management, availability search, booking creation, and views of upcoming bookings by classroom, customer, or across the system.
- **Web** (`ClassroomBookingWebApplication`): Spring Boot serves a static single-page UI at `/` and JSON REST endpoints under `/api` for customers, classrooms, equipment, room search, booking creation, and upcoming schedules. Validation failures return `400`, double-bookings return `409`.

Booking creation validates the selected customer and room, checks room requirements and availability, and persists the booking together with its booking user. PostgreSQL constraints provide a final safeguard against overlapping bookings.

The application uses a `Europe/Stockholm` clock with automatic daylight-saving changes. New bookings must start at or after the current time. Both the console and REST API reject past start times, including earlier times today; comparisons use instants so timezone offsets cannot bypass validation. The API returns `400` with `Booking start must not be in the past.`

## Requirements and design

- [Project scenario and functional requirements](PROJECT_SCENARIO.md)
- [Project requirements and submission checklist](PROJECT_REQUIREMENTS.md)
- [Requirement gaps and acceptance criteria](REQUIREMENT_GAPS.md)
- [UML class diagram and domain design](docs/uml-design.md)
- [MVC architecture and relational database model](docs/architecture.md)
- [Feature-by-feature implementation plan](docs/implementation-plan.md)
- [Gradual Spring Boot web application plan](docs/spring-boot-migration-plan.md)
- [Separate pre-deployment TypeScript migration task](docs/spring-boot-migration-plan.md#separate-pre-deployment-task--typescript-frontend-migration)
- [Equipment catalog management](docs/equipment-catalog.md)
- [Prioritized improvements and their impact](IMPROVEMENTS.md)

## Implementation assessment

Assessment date: 2026-11-30. Compared the current source with [PROJECT_REQUIREMENTS.md](PROJECT_REQUIREMENTS.md) and [PROJECT_SCENARIO.md](PROJECT_SCENARIO.md). All 11 functional requirements have implementations wired into the application; no required functional feature was found to be wholly missing. The database verification was subsequently completed; execution results are recorded below.

| Required feature | Status | Implementation evidence |
| --- | --- | --- |
| Register company and individual customers | Implemented | `CustomerService`, `CustomerController`, and `JdbcCustomerRepository` register and reload both customer types. |
| Manage classrooms and their attributes | Implemented | `ClassroomService`, `ClassroomController`, and `JdbcClassroomRepository` provide create, list, update, and delete, including equipment links. |
| Search by time, capacity, equipment, and accessibility | Implemented | `RoomSearchService` filters rooms with streams and excludes overlapping bookings through `JdbcBookingAvailabilityRepository`. |
| Create bookings linked to a customer and booking user | Implemented | `BookingController`, `BookingService`, and `JdbcBookingRepository` validate room fit and persist the associations transactionally. |
| Optional booking comments | Implemented | The console accepts comments and `JdbcBookingRepository` saves them in `bookings.comments`. |
| Prevent overlapping bookings | Implemented | Service/repository conflict checks plus the PostgreSQL exclusion constraint in `db/migrations/V1__initial_schema.sql`; adjacent intervals are allowed. |
| View upcoming bookings for a classroom | Implemented | Menu option 8, `BookingScheduleController`, `BookingScheduleService`, and `JdbcBookingRepository`. |
| View upcoming bookings for a customer | Implemented | Menu option 9 and the corresponding schedule query. |
| View all upcoming bookings | Implemented | Menu option 10; SQL filters by start time; SQL selects time/scope; the schedule service validates the cutoff and sorts chronologically with streams. |
| Persist and load data with SQL/JDBC | Implemented | Startup schema/seed initialization and JDBC repositories; customer/classroom operations demonstrate insert, update, delete, and retrieval. |
| Console interaction | Implemented | `Main` wires all controllers into `ConsoleMenu` and `ConsoleView`. |

### Remaining gaps and submission work

The High and Medium course improvements are implemented: isolated database verification, schedule streams, UML alignment, and consolidated schedule queries. See [requirement gaps](REQUIREMENT_GAPS.md) and the [improvement plan](IMPROVEMENTS.md) for evidence and the latest verification result.

- **Schedule streams:** `BookingScheduleService` rechecks the inclusive start cutoff with streams and sorts by start instant, then booking ID for consistent ties. SQL selects the classroom/customer scope before returning rows.
- **Shared schedule query implementation:** `JdbcBookingRepository` implements separate booking-write and schedule-read interfaces, sharing query execution and mapping. All three read methods use one query helper; the duplicate schedule repository is removed. Scoped requests bind their classroom/customer ID in SQL, and the full-system view includes every future booking.
- **Current UML:** [Domain and service diagrams](docs/uml-design.md) and the [architecture](docs/architecture.md) now reflect the sealed customer interface, records, `OffsetDateTime`, and service/controller responsibilities.
- **Course scope:** the 20-room demonstration inventory remains appropriate for this project. A broader class-comment review is deferred; this does not change the original assignment expectations.

OOP abstractions, immutable domain records, repository interfaces, exception-based validation/persistence errors, and JDBC resource management are present. Git history contains focused feature commits and feature-branch merges into `main`, including customer registration, classroom management, room search, booking creation, and schedule views.

Booking cancellation, rescheduling, recurrence, authentication, customer editing/deletion through the console, and equipment-catalog editing are not implemented console features. They are outside the supplied functional requirements and should only be added if the scope changes. Customer update/delete persistence methods already exist.

## Customer numbers

Customers have a permanent, database-assigned `customerNumber`, displayed consistently in the customer list, booking form, confirmation, and schedules. New registrations receive the next sequence value; adding, renaming, or deleting a customer never renumbers another customer. UUIDs remain the identifiers used for relationships and API requests.

Migration V2 assigns existing customers numbers once in database name/UUID order without changing their details or booking links. Earlier display numbers were temporary alphabetical positions, so legacy labels may change once during this upgrade. Sequence values are unique and are not reused; failed registrations and deletions can leave gaps.

## Technology

- Java 25 and Maven
- Spring Boot 3.5 (web layer: REST controllers, static frontend, bean wiring)
- Spring Data JPA and Hibernate are enabled in schema-validation-only mode; SQL migrations remain authoritative
- PostgreSQL 17
- JDBC and the PostgreSQL driver (the database remains PostgreSQL for both application entry points)
- HikariCP for Spring Boot's bounded PostgreSQL connection pool
- A lightweight JDBC migration runner for versioned schema setup
- Docker Compose for the local database
- JUnit 5, Spring MockMvc, and JaCoCo for testing and line-coverage enforcement

## Shared Neon training database

The job-training environment uses Neon managed PostgreSQL for actual classroom, customer, and booking persistence. The application uses its existing JDBC repositories and PostgreSQL constraints; no Supabase/Neon SDK or changes to booking rules are required. The Java console still runs on each developer's computer.

1. Create a dedicated Neon training project, preferably with PostgreSQL 17 to match the local setup. Choose a nearby region and obtain its direct or pooled connection details from **Connect**. The project is for demonstration data, separate from integration-test databases.
2. Copy `.env.example` to `.env` if it does not already exist. Set `JDBC_URL` as a PostgreSQL JDBC URL with TLS enabled. Replace the JDBC hostname, database, username, and password with the project details. Keep the password in the separate `POSTGRES_PASSWORD` field, quoted for Bash. `.env` is Git-ignored; credentials must not be committed.
3. With Java 25 and Maven configured as described below, start the app:

   ```bash
   bash scripts/run-neon.sh
   ```

The launcher loads `.env` and runs `mvn compile exec:java`. `JDBC_URL` overrides local host/port settings, so no Docker database is needed for this command. The console retains its startup initialization and one-time demonstration seed. Use the actual Neon hostname and TLS parameters from its connection details. For JDBC, the channel-binding parameter is `channelBinding=require`, rather than the libpq spelling `channel_binding=require`.

To verify persistence, register a demonstration customer (for example Alice), create a booking, note its reference, and restart the app. The customer and booking should remain available. Neon's SQL editor can also verify `SELECT * FROM bookings ORDER BY starts_at DESC;`. If a database connection fails, the app reports the failure rather than falling back to local PostgreSQL.

### Verify a registered customer in Neon

After registering a demonstration customer through the app, select the same branch and database in Neon's SQL editor and search by the registration email:

```sql
SELECT customer_id, display_name, email
FROM public.customers
WHERE lower(email) = lower('alice@example.test');
```

Replace the example email with the actual registration email. A returned row verifies that the customer is stored in Neon. Restarting the app and selecting List customers provides a second check that the record survives an application restart.

### Read-only database connection test

With the active Neon details in the private `.env`, run:

```bash
set -a && source .env && set +a
mvn -Ddb.connection=true -Dtest=DatabaseConnectionTest test
```

This test uses the application's connection factory and checks that PostgreSQL accepts a read-only transaction and a simple query. It does not initialize tables, seed data, or create/update/delete any records. It is safe to run against the shared training database and is skipped by default during ordinary `mvn test`. Passwords and project-specific connection details are not part of the test source.

A successful connection smoke test confirms connectivity and SQL execution; it does not replace the full persistence/integration suite.

The shared training database is for normal app workflows. Integration tests modify and delete fixtures and expect a known demonstration inventory: run `bash scripts/verify-db.sh` for an isolated local test database, or use a separate isolated Neon test branch/database. Never run the integration suite against the shared training database. The active `.env` selects Neon. For local Docker, restore the local settings from `.env.example` and unset `JDBC_URL` in the shell before starting the local app. Do not start Docker Compose with the Neon settings in `.env`.

Provider references: [Neon connections](https://neon.com/docs/connect/connect-from-any-app), [database branches](https://neon.com/docs/manage/branches), and [JDBC TLS configuration](https://jdbc.postgresql.org/documentation/ssl/).

## Run locally

1. Copy `.env.example` to `.env` and set a non-empty `POSTGRES_PASSWORD`.
2. Start PostgreSQL:

   ```bash
   docker compose up -d database
   ```

3. Export the required JDK and the `.env` settings, then run the app.

   **Git Bash (Windows):**

   ```bash
   export JAVA_HOME="C:/Program Files/Java/jdk-25.0.4.1"
   export PATH="$(cygpath -u "$JAVA_HOME")/bin:$PATH"
   set -a && source .env && set +a
   mvn compile exec:java
   ```

   **WSL:**

   Install a Linux Java 25 JDK inside WSL, then set `JAVA_HOME` to its installation directory (the path below is an example).

   ```bash
   export JAVA_HOME="/usr/lib/jvm/jdk-25"
   export PATH="$JAVA_HOME/bin:$PATH"
   set -a && source .env && set +a
   mvn compile exec:java
   ```

   Both `JAVA_HOME` paths are examples: substitute the full path to your installed Java 25 JDK, or keep an existing `JAVA_HOME` if it already selects Java 25. Git Bash uses a Windows JDK and converts its path with `cygpath -u` before adding it to `PATH`; WSL requires a Linux JDK. This project requires Java 25; the `pom.xml` sets `maven.compiler.release=25`. If multiple Java versions are installed, always export `JAVA_HOME` to the required JDK before running Maven — without it, the build fails with `release version 25 not supported` or `UnsupportedClassVersionError`.

   This pattern is generic and applies to any Java project: export `JAVA_HOME` to the required JDK, prepend its `bin` to `PATH`, then run Maven. The same approach works for any project that requires a specific Java version.

The local PostgreSQL port comes from `POSTGRES_PORT` in `.env`; `.env.example` uses `5433`. Docker Compose maps it to the container's internal port `5432` via `"${POSTGRES_PORT:-5433}:5432"`. To avoid a local port conflict, set another available port (for example, `5435`) in `.env` before starting PostgreSQL, then source `.env` as shown above so Maven uses the same port. No edit to `docker-compose.yml` is needed. On startup, the application initializes the schema and applies idempotent seed data. The 20 seeded classrooms and their attributes are demonstration inventory; replace them with the facility's verified inventory when available. The application supports classroom creation and deletion, so 20 is not enforced as a fixed maximum.

## Run the web app

Normal Spring Boot startup reads the managed database settings from the private project `.env`. Set `JDBC_URL`, `POSTGRES_USER`, and `POSTGRES_PASSWORD` there, then start with Java 25 configured:

```bash
mvn spring-boot:run
```

The JDBC URL may be shell-quoted in `.env`; the web configuration removes the surrounding quotes. Process environment variables override the file. Missing settings stop startup instead of falling back to local PostgreSQL. Local web runs must supply an explicit local JDBC URL.

Spring binds `JDBC_URL`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, and `app.database.seed-demo` into the typed `WebDatabaseProperties` configuration. It validates the JDBC URL and required credentials before constructing the pool.

The web app uses Hibernate/JPA repositories for customers, classrooms and equipment, booking contacts, bookings, and staff accounts. Hibernate validates the mapped schema at startup (`spring.jpa.hibernate.ddl-auto=validate`) and never creates, updates, or drops tables; the versioned SQL migrations remain authoritative and run before Hibernate initializes. The console keeps its JDBC repositories. `spring.jpa.open-in-view=false` avoids keeping persistence sessions open across web requests. HikariCP manages a bounded set of database connections. Defaults are 10 maximum connections and 1 minimum idle connection. Override these with `DB_POOL_MAX_SIZE` and `DB_POOL_MIN_IDLE`; connection timeout and maximum lifetime are configurable with `DB_POOL_CONNECTION_TIMEOUT_MS` and `DB_POOL_MAX_LIFETIME_MS`.

### Spring component wiring

`ClassroomBookingWebApplication` is the Spring Boot entry point. Component scanning discovers the REST controllers, security configuration, and supporting web components. `WebBeans` explicitly provides the application-service and persistence beans that depend on the domain repository interfaces:

```text
HTTP request
  -> REST controller
  -> application service
  -> domain repository interface
  -> JPA repository adapter
  -> EntityManager / Hibernate
  -> PostgreSQL through HikariCP
```

`WebBeans` binds `WebDatabaseProperties`, creates the Hikari `DataSource` and `ConnectionFactory`, and registers `DatabaseInitializer`. It also constructs `CustomerService`, `ClassroomService`, `RoomSearchService`, `BookingService`, and `BookingScheduleService` with constructor-injected repository interfaces and the booking clock. `@EntityScan` registers the persistence entities, while `@Import` registers the JPA adapters (`JpaCustomerRepository`, `JpaClassroomRepository`, `JpaEquipmentRepository`, `JpaBookingRepository`, `JpaBookingUserRepository`, `JpaBookingAvailabilityRepository`, and `JpaBookingScheduleRepository`). Spring Data JPA auto-configuration supplies the `EntityManagerFactory` and transaction manager used by those adapters.

The `entityManagerFactoryAfterMigrations` bean-factory post-processor adds `databaseInitializer` as a dependency of the `EntityManagerFactory`. Startup therefore runs versioned SQL migrations and optional demo seeding first, then Hibernate checks that the mapped tables and columns match the schema. Hibernate is validation-only; it does not own schema creation or migration. The same initializer is also used by the JDBC-backed console, but the web and console entry points wire different repository adapters.

### Hibernate persistence flow

Controllers validate and translate HTTP payloads, then delegate to application services. Services depend on domain repository interfaces, not on JPA entities or `EntityManager`. The web adapters convert between immutable domain records and JPA entities using `JpaMappings`; reads run in read-only transactions, and writes run in transactions so each persistence operation either commits fully or rolls back. `spring.jpa.open-in-view=false` keeps transaction and persistence-session boundaries in the adapters rather than extending them across response rendering.

Mutable customer, classroom, and staff-account entities use Hibernate `@Version` optimistic locking. If two overlapping transactions update the same record, only one write succeeds; the other returns HTTP 409 with a reload-and-retry message. Migration V5 adds the version columns with an initial value for existing rows.

Booking writes are coordinated in `JpaBookingRepository.save`: it locks the target classroom row, checks for an overlapping booking, finds or creates the booking contact, and persists the booking in one transaction. The database exclusion constraint remains a final overlap safeguard. `JpaBookingUsers.findOrCreate` additionally takes a transaction-scoped PostgreSQL advisory lock keyed by contact email before looking up or inserting a booking contact. This serializes same-email creates across different classroom transactions; the unique email constraint remains a database-level safeguard. Staff-account lifecycle operations use the mapped `StaffAccountEntity` and the same JPA transaction manager. Admin bootstrap and last-enabled-admin checks retain transaction-scoped PostgreSQL advisory locks.

Staff-account entity fields are encapsulated, and account responses never include password hashes. Password resets update the credential and revoke the target account's active sessions within the account-management transaction. First-admin bootstrap treats blank credentials as unset and only provisions an administrator when both values are present and the account table is empty.

To use the configured managed Neon database for the web app, run:

```bash
bash scripts/run-web-neon.sh
```

This loads the private project `.env`, requires its `JDBC_URL`, username, and password, and starts Spring Boot with those settings. It does not fall back to a local database if managed configuration is missing. On Windows, with Java 25 configured, run `scripts\run-web-neon.bat` using Git Bash. The local `.run-web.bat` helper delegates to the same launcher.

### Test a booking against Neon from the local web app

This walkthrough creates real records in the configured Neon database. Choose a future time and a room/time slot confirmed to be available; bookings are persisted and are not automatically removed.

1. With Java 25 and Maven configured, load the private Neon settings and allow the local HTTP session cookie:

   ```bash
   set -a
   source .env
   set +a
   export SESSION_COOKIE_SECURE=false
   mvn spring-boot:run
   ```

   Keep the app running. This uses the `JDBC_URL`, `POSTGRES_USER`, and `POSTGRES_PASSWORD` loaded from `.env`; do not start Docker Compose or the integration-test suite for this Neon walkthrough.

2. Open <http://localhost:8080/login> and sign in with an existing Neon staff/admin account. Do not set bootstrap credentials to reset an existing account; bootstrap only provisions when the staff-account table is empty.
3. Open **Customers** and register a clearly labelled test customer with an email you control, unless you already have a suitable test customer.
4. Open **Book a room**, choose a future start and end time, and select **Find available rooms**. Select a room shown as available, enter the test customer and booking contact details, and submit the booking.
5. Confirm the success response, then open **Schedule** and verify the booking appears. Refresh the page to confirm it was read back from Neon. Stop the local app with `Ctrl+C` when done.

Use only a slot intended for testing: the booking is written to Neon and remains there after the local app stops.

Web startup uses the JDBC `DatabaseInitializer` and the project's versioned JDBC migration runner. A clean database runs `db/migrations/V1__initial_schema.sql`; an existing database with the complete legacy schema is recorded at V1 without rerunning the creation script. Incomplete legacy schemas and databases with a newer version stop startup. Applied versions and SHA-256 checksums are recorded in `schema_migrations`, so editing an applied script is rejected. Add future migrations as numbered SQL files and register them in `SchemaMigrationRunner`. Demonstration inventory is not seeded during normal web startup; set `app.database.seed-demo=true` only for a development/test run that needs the sample rooms. The browser verification script enables this setting for its containerized PostgreSQL test database. Verification scripts use containerized PostgreSQL test databases, not Neon. The browser runner supplies its test database JDBC URL explicitly. The configured managed JDBC connection was verified on 2026-12-07 using `DatabaseConnectionTest`, which enforces server-side read-only mode and does not initialize schema or change data.

To verify Hibernate mappings and execute a read-only query against the configured database without running migrations or seed logic, source `.env` and run the opt-in probe:

```bash
set -a
source .env
set +a
mvn --batch-mode --no-transfer-progress -Ddb.hibernate.connection=true -Dtest=HibernateDatabaseConnectionTest test
```

`HibernateDatabaseConnectionTest` bootstraps Hibernate with schema-validation-only mode, enforces PostgreSQL transaction read-only mode, and runs an HQL customer count query. It does not start the web application or invoke `DatabaseInitializer`. On Linux, if Java 25 is not installed locally, the same check can run in Maven's Java 25 container:

```bash
docker run --rm --network host -v "$PWD:/workspace" -w /workspace maven:3-eclipse-temurin-25 \
  bash -lc 'set -a; source .env; set +a; mvn --batch-mode --no-transfer-progress -Ddb.hibernate.connection=true -Dtest=HibernateDatabaseConnectionTest test'
```

The Hibernate-only Neon probe passed on 2026-12-22; schema validation and the HQL read-only query completed successfully.

Then open http://localhost:8080. The page has four tabs: **Customers**, **Classrooms**, **Book a room**, and **Schedule**. The JDBC migration runner prepares the schema before the server accepts requests.

To book from the browser, open **Book a room**, enter the start/end times and room requirements, and select **Find available rooms**. Choose **Book** beside an available room, select a registered customer, enter the booking contact's name/email and optional comments, and confirm. You can also start with **Book** beside a room in **Classrooms** to check that room's availability. Register a customer in **Customers** first if the customer list is empty.

Changing search inputs clears the room selection so availability must be checked again. A successful booking leaves the classroom name/number, customer details, Stockholm times, and comments visible; internal UUIDs are hidden. The confirmation shows **Classroom nr** and **Customer nr**, matching the full UI directories rather than filtered search positions. These are display list numbers and can change when directory entries are added, removed, or renamed; they are not permanent database IDs. Conflicts preserve the entered contact details so you can change the dates or room and retry. Use **Register a new customer** in the booking form to register and return to the selected room without restarting the flow.

The Spring Boot plugin attaches an executable web JAR with the `web` classifier. Run the console through its Maven entry point and the packaged web app as follows:

```bash
mvn package
mvn exec:java                                                   # console (Main)
java -jar target/classroom-booking-system-1.0.0-SNAPSHOT-web.jar    # web (Spring Boot)
```

The classroom and booking forms list the existing equipment catalog from `/api/equipment`, including **PROJECTOR** and **WHITEBOARD**. Enter multiple names separated by commas. Adding new equipment through the web UI is recorded as a future feature.

Classroom rows offer **Edit**, **Book**, and **Delete** actions. Edit pre-fills the classroom form and retains entered values if saving fails. Schedules use numbered customer/classroom dropdowns instead of UUID inputs and display the same numbers with their names in the results. All web booking input and schedule times use `Europe/Stockholm`, even when the browser is in another timezone. Skipped and repeated daylight-saving times are rejected with an explanation.

### REST API

| Method | Path | Purpose |
| --- | --- | --- |
| `GET`/`POST` | `/api/customers` | List / register customers (`type` is `COMPANY` or `INDIVIDUAL`) |
| `GET`/`POST` | `/api/classrooms` | List / create classrooms |
| `PUT`/`DELETE` | `/api/classrooms/{id}` | Update / delete a classroom |
| `GET` | `/api/equipment` | Equipment catalog |
| `GET` | `/api/rooms/search` | Available rooms (`minCapacity`, `accessible`, `equipment`, `startsAt`, `endsAt`) |
| `POST` | `/api/bookings` | Create a booking (`409` on conflict, `400` on validation errors) |
| `GET` | `/api/bookings/upcoming` | Upcoming bookings (`scope=all\|classroom\|customer`, optional `id`) |

Errors return JSON: `{"error": "..."}`. Timestamps are ISO-8601 `OffsetDateTime` values.

The web API validates required names, customer types, email formats, booking IDs/timestamps, positive classroom capacity, and nonblank equipment entries. Invalid request bodies and query/path parameters return JSON `400` responses; multiple payload validation messages are deduplicated and sorted. Booking time ordering, room requirements, and availability remain checked by the shared domain/services. Persistence failures return a generic `500` message while diagnostic details are logged on the server.

For booking creation, omitted or zero `minCapacity` defaults to 1; negative values are rejected. Equipment and comments may be omitted, and accessibility defaults to false. Web test customer fixtures use Alice (`alice@example.test`).

Missing classroom updates/deletions return JSON `404`; deleting a classroom with bookings returns JSON `409`. Successful update/delete status codes remain `200` and `204`. API response records preserve the existing field names, timestamp strings, and empty-string representation of omitted comments.

The web layer reuses the existing services and JDBC repositories; `WebBeans` wires them as Spring beans, and `ApiExceptionAdvice` maps `IllegalArgumentException`/`EquipmentNotRegisteredException` to `400` and `BookingDuplicateException` to `409`. The web layer requires session authentication; see the login setup below.

## Staff login (basic session authentication)

See [Authentication and authorization requirements](docs/auth-requirements.md) for the access policy, acceptance criteria, and gradual delivery sequence.

Staff login accounts are stored separately from customers and booking contacts. Migration V3
adds `staff_accounts` with normalized, unique email addresses, encoded passwords, a `STAFF`
or `ADMIN` role, enabled status, and creation time. Existing records are preserved.

To provision the first administrator, supply `BOOTSTRAP_ADMIN_EMAIL` and
`BOOTSTRAP_ADMIN_PASSWORD` in the process environment before starting the web application.
The password must contain at least 15 Unicode code points and at most 72 UTF-8 bytes. Set both variables or neither;
incomplete bootstrap settings fail before accessing the database. No default
credentials are provided. Provisioning only runs while the account table is empty, uses a
transaction and database lock, and never resets an existing account. Remove both variables
after the first successful startup. Do not commit credentials.

Open `/login` and sign in with the provisioned account email and password. Spring Security
serves the login page, rotates the session ID after login, and requires authentication for the
application and APIs. API requests without a session return JSON `401`; browser navigation
redirects to login. Use the **Log out** button to invalidate the session.

Session cookies use `HttpOnly` and `Secure`, with a configurable SameSite policy. For local HTTP only, explicitly set
`SESSION_COOKIE_SECURE=false` in `.env` or the process environment before startup. For example:
`SESSION_COOKIE_SECURE=false bash scripts/run-web-neon.sh`. Keep secure cookies enabled with
production HTTPS. `SESSION_TIMEOUT` configures the idle timeout (default `30m`).
`SESSION_COOKIE_SAME_SITE` configures the cookie policy (`lax`, `strict`, or `none`).
`none` requires secure cookies over HTTPS.

Login attempts are throttled per normalized username and remote address. By default, five
failed attempts within 15 minutes block further password checks for that pair for 15 minutes;
a successful login clears its failure state. Both durations and the failure limit are
configurable with `app.security.login-throttling.max-failures`,
`app.security.login-throttling.failure-window`, and
`app.security.login-throttling.block-duration`. The bounded in-memory tracker is intended for
the current single-instance deployment; when it is full, new untracked login keys are rejected
until expired entries free capacity. Multi-instance deployments need a shared limiter.

`GET /api/auth/me` returns only the current username and roles. Public `GET /api/auth/csrf`
returns the CSRF header name, parameter name, and token for the current session. Login, logout,
and business writes require CSRF; the frontend sends the token automatically and obtains a
fresh token after login. Logout uses `POST /logout`. Sessions are held in memory and lost on restart.

STAFF and ADMIN can register customers, browse classrooms/equipment, search availability,
create bookings, and view schedules. **Only ADMIN can create, edit, or delete classrooms.**
Unlisted endpoints and HTTP methods are denied. Staff do not see classroom management controls;
permissions are enforced on the server even when requests are made directly.

Account management, session revocation after account changes, and booking attribution are
implemented. Login throttling is enabled with configurable temporary blocks. The console
remains a privileged local tool independent of web roles. See the
[authorization requirements](docs/auth-requirements.md) for the endpoint policy.

## Console features

Use the menu to:

- Register company and individual customers and list registered customers.
- List, create, update, and delete classrooms, including capacity, equipment, and accessibility attributes.
- Search for rooms by time range, capacity, required equipment, and accessibility.
- Create a booking for a registered customer, with a booking-user identity and optional comments.
- View upcoming bookings by classroom, by customer, or across the system.

Choose the booking or search **date** first: enter `today` explicitly to use today's date in `Europe/Stockholm`, or enter another date as `YYYY-MM-DD`. Then enter the start and end times as `H:MM` or `HH:MM`. The selected date is displayed and applies to both times; the end must be later on the same day. Single-digit hours such as `9:00` are accepted; displayed times use two-digit hours. Seconds and timezone offsets are not entered:

```text
Booking date (today or YYYY-MM-DD, Europe/Stockholm): today
Start time (Europe/Stockholm, H:MM or HH:MM): 9:00
End time (same day, H:MM or HH:MM): 11:30
```

Schedules use the same local format. The application applies the winter/summer offset automatically and keeps `OffsetDateTime`/PostgreSQL `TIMESTAMPTZ` internally; existing database data needs no migration. Invalid dates, seconds, and the missing/repeated local times during clock changes are rejected with a clear message. This console format is a usability choice, not an additional course requirement.

When creating a booking (option 11), find the customer by name or email instead of entering a customer UUID. Names support partial, case-insensitive matches; email matching is case-insensitive and exact. If several customers match, select a numbered result. Choose an available classroom by its displayed number rather than UUID. Upcoming bookings by classroom (option 8) also uses numbered selection. Enter `0` to cancel customer or classroom selection. Equipment names also ignore letter case; for example, `projector, whiteboard` matches `PROJECTOR` and `WHITEBOARD`.

During booking creation, every prompt accepts `back` to return to the previous step and `cancel` to return to the menu without saving. Back at the customer search returns to the menu; Back in multiple customer matches returns to the search. Numbered selections also accept `0` to cancel. Previous field values are shown when revisited; Enter keeps them, and `-` clears optional equipment or comments. Invalid answers repeat the current prompt. Available rooms are recalculated after requirements change. If no room matches, choose Change date or time, Change room requirements, or Cancel. Customer and booking-user details are preserved. Changing times keeps room requirements, and changing requirements keeps the selected times; availability is checked again. Back still returns to the previous requirements step.

After a booking is saved, the console displays its booking reference, customer name and email, classroom name, start and end times in `Europe/Stockholm`, and any comments. The confirmation stays on screen until Enter is pressed to return to the menu.

Stop PostgreSQL with:

```bash
docker compose down
```

## Tests and coverage

Latest full verification (2026-12-29): **93.69% line coverage (92% gate passed)** using `mvn --batch-mode --no-transfer-progress -Ddb.integration=true clean verify` against a containerized PostgreSQL 17 test database. The suite includes `WebApiTest` (MockMvc, mocked repositories — no database required), `WebDatabaseIntegrationTest` (real HTTP and PostgreSQL), and custom migration tests for clean setup, existing-schema baseline/data preservation, checksum verification, partial-schema rejection, and newer-version rejection.

For a full local verification with Java 25, Maven, Docker, and Docker Compose installed:

```bash
bash scripts/verify-db.sh
```

This starts a PostgreSQL 17 test container on an available localhost port, waits for readiness, and runs `mvn -Ddb.integration=true clean verify`. It generates a temporary password and removes the container and its data afterward, including when verification fails. It sets `JDBC_URL` to the containerized test database for the real web integration tests; it does not need `.env` or use the development/Neon database. The clean build ensures coverage is measured from this run only.

Run the browser booking script checks with Node.js (no database required):

```bash
node scripts/test-web-booking.cjs
```

For real Chromium checks against a containerized PostgreSQL test database:

```bash
# Set WEB_BROWSER_BIN if Chromium is not on PATH or in the Playwright browser cache.
bash scripts/verify-web-ui.sh
```

This builds and starts a separate web app on a random localhost port and cleans up its app process and test database afterward. It requires Java 25, Maven, Docker Compose, Node.js 22+, and Chromium with its Linux runtime libraries. It uses Alice/Alex fixtures and leaves the development database untouched. Optional `WEB_SMOKE_SCREENSHOT` saves a mobile schedule screenshot. The headless browser runs with the browser timezone set to Los Angeles to check that displayed booking times still use Stockholm.

The JavaScript checks execute the shipped code with DOM/fetch adapters and Alice customer fixtures. The checks cover numbered room/customer selection, request payloads, duplicate-submission prevention, stale searches, empty customer lists, registration during booking, equipment catalog/retry, conflicts, and persistent confirmation. They do not replace a real-browser visual or accessibility check.

Run the console customer-booking flow tests without starting PostgreSQL:

```bash
mvn -Dtest=ConsoleMenuTest test
```

The automated console test exercises customer registration, qualifying-room selection, and booking creation, then checks the menu output and saved customer. Unit tests cover domain validation and service behavior. The broader test suite can be run with:

```bash
mvn test
```

Valid console test inputs select a date such as `2026-12-01` or `today`, followed by a start time such as `9:00` and an end time such as `10:30` on the same day in `Europe/Stockholm`. Expected domain/database timestamps also omit seconds in their test literals but retain an offset, for example `2026-12-01T09:00+01:00`, because they represent stored instants. Explicit seconds remain only in tests for rejected console input, sub-minute cutoff boundaries, and minute-only display of existing precise timestamps.

Database integration tests are skipped by default; `mvn test` alone does not verify PostgreSQL behavior. To use an already configured **development/test database** instead of the isolated runner, start PostgreSQL and load `.env`:

```bash
set -a && source .env && set +a
mvn -Ddb.integration=true clean verify
```

The Maven build enforces a minimum of 92% line coverage during `verify`. JaCoCo writes its report to `target/site/jacoco/index.html`. Run `bash scripts/verify-db.sh` to measure coverage from a clean build with the isolated PostgreSQL integration suite. Integration tests exercise console customer registration, room search, and booking creation against PostgreSQL, and check repeatable schema initialization, seeded classroom/equipment relationships, email uniqueness, and booking-overlap constraints.

## UML class diagram

```mermaid
classDiagram
    class Customer {
        <<interface>>
        +UUID id()
        +String name()
        +String email()
    }
    class CompanyCustomer
    class IndividualCustomer
    class BookingUser {
        +UUID id
        +String name
        +String email
    }
    class Classroom {
        +UUID id
        +String name
        +int seatingCapacity
        +Set~Equipment~ equipment
        +boolean accessible
        +meetsRequirements(RoomRequirements) boolean
    }
    class Equipment {
        +UUID id
        +String name
    }
    class RoomRequirements {
        +int requiredCapacity
        +Set~Equipment~ requiredEquipment
        +boolean accessibilityRequired
    }
    class Booking {
        +UUID id
        +UUID customerId
        +UUID bookingUserId
        +UUID classroomId
        +OffsetDateTime startsAt
        +OffsetDateTime endsAt
        +String comments
        +overlaps(start, end) boolean
    }

    Customer <|.. CompanyCustomer
    Customer <|.. IndividualCustomer
    Classroom "1" o-- "0..*" Equipment : has
    Customer "1" <-- "0..*" Booking : customer
    BookingUser "1" <-- "0..*" Booking : created by
    Classroom "1" <-- "0..*" Booking : reserved
```

The detailed implementation diagrams, including services, repository abstractions, booking creation, and schedule processing, are in [docs/uml-design.md](docs/uml-design.md).

## Git workflow

Implement one feature at a time on a short-lived branch from `main`. Keep commits small and focused, with messages that explain the change. After review and verification, merge the completed feature branch back into `main`. See the [implementation plan](docs/implementation-plan.md) for the planned feature sequence.

Authenticated staff and administrators can cancel and reschedule bookings while preserving
history. Cancellation retains the booking and releases its slot; rescheduling checks overlaps
and requires the latest booking version. See [the booking lifecycle API](docs/booking-lifecycle.md)
for routes, request formats and migration details.

## Equipment catalog

Administrators can add equipment types in the Classrooms tab. New types immediately appear
in classroom and room-search suggestions; assign a type to the rooms that actually have it.
Names are normalized and duplicates are rejected. Staff retain read/search access.
See [equipment catalog management](docs/equipment-catalog.md) for the API and validation rules.

## Recurring bookings

Recurring daily, weekly and monthly bookings are available through the staff/admin series API.
See [recurring bookings](docs/recurring-bookings.md) for payloads, calendar rules, atomic conflict
handling, and individual or future-series cancellation.
