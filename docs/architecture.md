# Classroom Rental App Architecture

The application is a Java program with two presentation front ends over one shared core: the original console MVC and a Spring Boot web layer (REST controllers plus a static single-page frontend). The core uses a small DDD-inspired domain model. Application services coordinate use cases and repository interfaces abstract persistence. The console uses JDBC adapters; the web runtime uses Hibernate/JPA adapters. PostgreSQL stores customers, booking users, classrooms, equipment, bookings, and staff accounts.

## Runtime architecture

```mermaid
flowchart TB
    Operator[Facility company booking user]
    Browser[Browser single-page UI<br/>static/index.html]

    subgraph Application[Java application]
        subgraph WebPresentation[Web presentation - Spring Boot]
            WebApp[ClassroomBookingWebApplication<br/>embedded Tomcat]
            WebControllers[REST controllers<br/>customers classrooms search bookings schedule]
            Advice[ApiExceptionAdvice<br/>400 validation 404 not found 409 conflict]
            Beans[WebBeans<br/>service and repository wiring]
        end

        subgraph Presentation[Console view and controller]
            Menu[ConsoleMenu<br/>dispatches actions]
            View[ConsoleView<br/>prompts and output]
            CustomerController[CustomerController]
            ClassroomController[ClassroomController]
            BookingController[BookingController]
            RoomSearchController[RoomSearchController]
            ScheduleController[BookingScheduleController]
        end

        subgraph Model[Model: domain and application services]
            Domain[Customer, Classroom, Booking<br/>RoomRequirements, Equipment]
            CustomerService[Customer service<br/>register company or individual]
            ClassroomService[Classroom service<br/>manage 20 classrooms]
            RoomSearch[Room search service<br/>availability and requirements]
            BookingService[Booking service<br/>create booking]
            ScheduleService[Booking schedule service<br/>filter and sort upcoming bookings]
        end

        subgraph Persistence[Persistence abstraction]
            CustomerRepo[CustomerRepository]
            ClassroomRepo[ClassroomRepository]
            BookingRepo[BookingRepository]
            ScheduleRepo[BookingScheduleRepository]
            AvailabilityRepo[BookingAvailabilityRepository]
            BookingUserRepo[BookingUserRepository]
        end

        subgraph JdbcLayer[JDBC implementations]
            JdbcCustomer[JdbcCustomerRepository]
            JdbcClassroom[JdbcClassroomRepository]
            JdbcBooking[JdbcBookingRepository]
            JdbcBookingUser[JdbcBookingUserRepository]
            JdbcAvailability[JdbcBookingAvailabilityRepository]
            DatabaseManager[DatabaseManager factory<br/>one instance per runtime]
        end

        subgraph JpaLayer[Hibernate JPA implementations]
            JpaCustomer[JpaCustomerRepository]
            JpaClassroom[JpaClassroomRepository]
            JpaBooking[JpaBookingRepository]
            JpaAvailability[JpaBookingAvailabilityRepository]
            JpaSchedule[JpaBookingScheduleRepository]
            JpaBookingUser[JpaBookingUserRepository]
            StaffAccounts[AccountStore and StaffAccountEntity]
            Hibernate[Hibernate EntityManagerFactory<br/>HikariCP]
        end
    end

    subgraph Docker[Docker Compose]
        DB[(PostgreSQL 17 container)]
    end

    subgraph SharedBackend[Shared training environment]
        Neon[(Neon managed PostgreSQL)]
    end

    Browser -->|HTTP JSON| WebApp
    WebApp --> WebControllers
    WebControllers --> Advice
    WebControllers --> Beans
    Operator --> Menu
    Menu --> View
    Menu --> CustomerController
    Menu --> ClassroomController
    Menu --> BookingController
    Menu --> RoomSearchController
    Menu --> ScheduleController

    Beans --> CustomerService
    Beans --> ClassroomService
    Beans --> RoomSearch
    Beans --> BookingService
    Beans --> ScheduleService

    CustomerController --> CustomerService
    ClassroomController --> ClassroomService
    BookingController --> BookingService
    RoomSearchController --> RoomSearch
    ScheduleController --> ScheduleService

    CustomerService --> Domain
    ClassroomService --> Domain
    RoomSearch --> Domain
    BookingService --> Domain

    CustomerService --> CustomerRepo
    ClassroomService --> ClassroomRepo
    RoomSearch --> ClassroomRepo
    RoomSearch --> AvailabilityRepo
    BookingService --> CustomerRepo
    BookingService --> ClassroomRepo
    BookingService --> BookingRepo
    ScheduleService --> ScheduleRepo

    CustomerRepo -. implemented by .-> JdbcCustomer
    ClassroomRepo -. implemented by .-> JdbcClassroom
    BookingRepo -. implemented by .-> JdbcBooking
    ScheduleRepo -. implemented by .-> JdbcBooking
    AvailabilityRepo -. implemented by .-> JdbcAvailability
    BookingUserRepo -. implemented by .-> JdbcBookingUser
    CustomerRepo -. web adapter .-> JpaCustomer
    ClassroomRepo -. web adapter .-> JpaClassroom
    BookingRepo -. web adapter .-> JpaBooking
    ScheduleRepo -. web adapter .-> JpaSchedule
    AvailabilityRepo -. web adapter .-> JpaAvailability
    BookingUserRepo -. web adapter .-> JpaBookingUser
    JdbcCustomer --> DatabaseManager
    JdbcClassroom --> DatabaseManager
    JdbcBooking --> DatabaseManager
    JdbcBookingUser --> DatabaseManager
    JdbcAvailability --> DatabaseManager
    JpaCustomer --> Hibernate
    JpaClassroom --> Hibernate
    JpaBooking --> Hibernate
    JpaAvailability --> Hibernate
    JpaSchedule --> Hibernate
    JpaBookingUser --> Hibernate
    StaffAccounts --> Hibernate
    Hibernate --> DB
    Hibernate -. JDBC_URL override .-> Neon
    DatabaseManager --> DB
    DatabaseManager -. JDBC_URL override .-> Neon
```

### Web layer (Spring Boot)

- **Entry point — `ClassroomBookingWebApplication`:** Spring Boot application with embedded Tomcat on port `8080` (`SERVER_PORT` override). The console entry point `Main` is unchanged; `spring-boot-maven-plugin` uses `<classifier>web</classifier>` so the console jar still runs `Main`.
- **Wiring — `WebBeans`:** declares the Hikari datasource, Hibernate-backed repository adapters, services, `RoomRequirementsFactory`, and the `ConnectionFactory` used by versioned SQL migrations. Migrations initialize the schema before Hibernate validates it and before the web server accepts requests.
- **Controllers — `com.classroombooking.web.controller`:** thin REST adapters over the same application services the console uses. They translate JSON/query parameters into service calls and map domain records to response maps. No SQL or domain rules live here.
- **Errors — `ApiExceptionAdvice`:** invalid input → `400`, missing resources → `404`, booking and concurrent-update conflicts → `409`, all as `{"error": "..."}`.
- **Frontend — `static/index.html`:** dependency-free single-page UI (Customers, Classrooms, Search & Book, Schedule) calling the REST API with `fetch`.

Both front ends share `CustomerService`, `ClassroomService`, `RoomSearchService`, `BookingService`, and `BookingScheduleService`, but wire different repository adapters: the console uses JDBC and the web app uses Hibernate/JPA. Web staff-account persistence also uses Hibernate/JPA; PostgreSQL advisory locks remain transaction-scoped for bootstrap and last-admin protection. Mutable web customer, classroom, and staff-account entities use `@Version`; see the [optimistic locking feature design](optimistic-locking.md).

### MVC responsibilities

- **View — `ConsoleView`:** displays the menu, prompts for input, formats search results and bookings, and reports validation errors. It contains no booking or SQL rules.
- **Controllers — customer, classroom, booking, and schedule controllers:** translate console input into service calls, select the relevant use case, and pass results/errors back to the view. Controllers do not contain SQL or domain rules.
- **Model — domain objects and application services:** stores customer/classroom/booking state and enforces booking/search rules. Services coordinate repository calls; JDBC and Hibernate adapters implement persistence for their respective entry points.

### Design principles

- **DDD (lightweight):** keep the problem model focused on `Customer`, `Classroom`, `Booking`, `RoomRequirements`, and `Equipment`. Treat `Booking`, `Customer`, and `Classroom` as aggregate roots, and have services coordinate invariants that require checking existing bookings. Keep repository interfaces near the model boundary; JDBC details stay in infrastructure.
- **SOLID:** **Single responsibility** keeps console controllers, application services, domain objects, and persistence adapters focused. **Open/closed** keeps customer-specific behavior behind the `Customer` abstraction instead of spreading type checks across services. **Liskov substitution** requires both customer subtypes to work wherever a `Customer` is expected. **Interface segregation** keeps customer, classroom, and booking persistence contracts separate. **Dependency inversion** makes services depend on repository interfaces, with entry-point-specific adapters supplied at startup.
- **KISS:** keep two thin presentation layers (console MVC and REST controllers) over one small set of domain/services/repositories, and only the tables required by the supplied scope. Both front ends call the same services. Avoid adding authentication, recurring bookings, cancellation workflows, or other unrequested features.
- **Singleton:** use one `DatabaseManager` instance as the JDBC connection factory/configuration holder. It creates a fresh `Connection` per unit of work; never share a live JDBC `Connection` as a singleton. Obtain it once during application startup and pass it into JDBC repositories. The console obtains its factory through `getInstance()`. The web runtime creates one Spring-managed factory from the imported managed JDBC settings; all its repositories share that bean.

### Console time conversion

`BookingTimeFormat` keeps input/display formatting in the presentation layer. Booking and search select a date first (`today` explicitly or `YYYY-MM-DD`), followed by start and end times (`H:MM` or `HH:MM`). The console resolves `today` in `Europe/Stockholm` and stores that date immediately so revisiting prompts cannot change it at midnight. Both times use the selected date, and the end must be later on the same day. The view displays full dates and padded hours without seconds or offsets. The adapter uses `Europe/Stockholm` rules and rejects invalid or ambiguous local times around daylight-saving transitions. Services and JDBC continue to use `OffsetDateTime`/`TIMESTAMPTZ`; no schema or stored-data conversion is required.

### Schedule queries

`BookingScheduleService` reads an injected clock and calls the matching all-upcoming, classroom, or customer method on `BookingScheduleRepository`. A single `JdbcBookingRepository` implements both booking and schedule ports. Its shared query helper binds the cutoff and optional classroom/customer ID, so scoped requests do not retrieve unrelated bookings. Streams recheck the inclusive cutoff and sort by start instant, with booking UUID text as a stable tie-breaker. Controllers delegate to services. Existing composite indexes support scoped lookups; a `starts_at` index supports the full-system cutoff query. The all-upcoming view intentionally includes every future reservation, without an arbitrary date limit. See the [current UML](uml-design.md) for signatures and flows.

### Request flow

1. `ConsoleView` gathers the requested date/time range, capacity, equipment, accessibility needs, customer, booking user, and optional comments.
2. A controller translates the input to a request and calls `RoomSearchService`, which checks classroom attributes and existing bookings.
3. The controller presents matching rooms. When a room is selected, it calls `BookingService` to validate again and save the booking.
4. JDBC repositories use parameterized SQL and a transaction for the conflict check and booking insert. Results return through the controller to the console view.

## Relational data model

```mermaid
erDiagram
    CUSTOMERS {
        uuid customer_id PK
        varchar customer_type
        varchar display_name
        varchar email
        varchar phone
    }

    BOOKING_USERS {
        uuid booking_user_id PK
        varchar name
        varchar email
    }

    CLASSROOMS {
        uuid classroom_id PK
        varchar name
        int seating_capacity
        boolean accessible
    }

    EQUIPMENT {
        uuid equipment_id PK
        varchar name UK
    }

    CLASSROOM_EQUIPMENT {
        uuid classroom_id PK, FK
        uuid equipment_id PK, FK
    }

    BOOKINGS {
        uuid booking_id PK
        uuid customer_id FK
        uuid booking_user_id FK
        uuid classroom_id FK
        timestamptz starts_at
        timestamptz ends_at
        text comments
    }

    CUSTOMERS ||--o{ BOOKINGS : has
    BOOKING_USERS ||--o{ BOOKINGS : creates
    CLASSROOMS ||--o{ BOOKINGS : reserved_for
    CLASSROOMS ||--o{ CLASSROOM_EQUIPMENT : has
    EQUIPMENT ||--o{ CLASSROOM_EQUIPMENT : assigned_to
```

`CLASSROOM_EQUIPMENT` represents the many-to-many relationship between rooms and equipment. A booking references exactly one customer, one booking user, and one classroom. Equipment and accessibility requirements are matched against classroom data when searching and validating the booking. The classroom table is not constrained to exactly 20 rows so the inventory can be managed. `src/main/resources/db/seed.sql` currently contains clearly labeled demonstration room attributes because the facility's verified inventory was not included in the requirements; replace them when the actual inventory is provided.

## Database environments

The shared job-training environment uses Neon managed PostgreSQL for actual app data. The console and the Spring Boot web app run locally, and the existing JDBC repositories connect to Neon using `JDBC_URL`, `POSTGRES_USER`, and `POSTGRES_PASSWORD` loaded from the Git-ignored `.env`. Credentials remain separate from the JDBC URL and are never included in documentation or test fixtures. `bash scripts/run-neon.sh` loads this file and starts the console application. The web app imports `.env` directly through Spring configuration, so `mvn spring-boot:run` uses the managed Neon JDBC settings without a separate shell-loading step. Shell quotes around values are removed by the web configuration reader; process environment variables override the file. The web app requires an explicit JDBC URL and credentials and stops startup when they are missing.

The JDBC URL overrides the generated local host/port URL. TLS settings come from the Neon connection details; the JDBC property is `channelBinding=require`, whereas Neon's generic PostgreSQL URL uses `channel_binding=require`. Direct and pooled hosts can be used.

The application startup initializer creates the schema and applies the demonstration seed once, including `btree_gist` for overlapping-booking protection. A live training-environment check verified successful JDBC connectivity, application initialization, and 20 persisted classrooms. This is connection/startup evidence, not a claim that the full integration suite ran against Neon.

Docker Compose remains the local development option, with the `classroom-booking-data` volume and settings from `.env.example`. The console default local URL is `jdbc:postgresql://localhost:5433/classroom_booking`; a local web run requires this URL explicitly in `JDBC_URL`. Selecting Docker requires local database credentials; clear an inherited managed `JDBC_URL` for the console, or supply an explicit local `JDBC_URL` for the web app. Docker Compose must not be started with the shared Neon credentials in `.env`.

### Connection and persistence checks

`DatabaseConnectionTest` is enabled only with `-Ddb.connection=true`. It connects through the same `DatabaseManager` used by the app, opens a read-only transaction, executes a basic PostgreSQL query, verifies the transaction is read-only, and rolls it back. It does not initialize schema or modify training data.

```bash
set -a && source .env && set +a
mvn -Ddb.connection=true -Dtest=DatabaseConnectionTest test
```

The full integration suite uses `-Ddb.integration=true`, initializes schema and fixtures, and can update/delete records. It belongs on an isolated Docker database or isolated Neon test branch, never the shared training database. The isolated local runner is:

```bash
bash scripts/verify-db.sh
```

That runner overrides inherited database settings, clears `JDBC_URL`, and starts a PostgreSQL test container. The browser runner disables the private `.env` import and supplies the container's JDBC URL explicitly. CI also uses containerized PostgreSQL for integration tests. Supabase remains an alternative managed PostgreSQL provider discussed in the [web enhancement approach](../FURTHER_ENHANCEMENTS.md).

Booking lifecycle writes use a dedicated transactional JPA adapter and optimistic booking
versions. PostgreSQL records history snapshots in the same transaction, including console
inserts. Cancelled bookings remain stored and release their time slots in both adapters.
See [booking cancellation, rescheduling and history](booking-lifecycle.md) for API, schema,
concurrency, migration and verification details.

Recurring booking creation and future cancellation use a web application service transaction
spanning the existing booking/lifecycle ports and a JPA series metadata adapter. The console
continues to use JDBC. See [recurring bookings](recurring-bookings.md) for rule semantics,
API contracts, migration and transaction behavior.

Equipment catalog creation follows controller → application service → dedicated domain write
port → JPA adapter. The adapter owns a transaction-scoped PostgreSQL advisory lock covering
case-insensitive duplicate detection and insertion. Existing catalog reads and console JDBC
wiring are preserved. See [equipment catalog management](equipment-catalog.md).
