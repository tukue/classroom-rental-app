# Classroom Rental App — Requirements and UML Design

This document describes the implemented Java 25 console application. PostgreSQL 17 stores the data through JDBC. The scope is customer registration, classroom management, availability search, booking creation, and upcoming schedules. The starter inventory contains 20 demonstration classrooms.

## Domain class diagram

Records have private final components and public accessors; the diagram lists those accessors. Relationships on `Booking` are persisted as UUID foreign keys rather than mutable object references.

```mermaid
classDiagram
    class Customer {
        <<interface>>
        +id() UUID
        +name() String
        +email() String
    }
    class CompanyCustomer {
        <<record>>
        +id() UUID
        +name() String
        +email() String
    }
    class IndividualCustomer {
        <<record>>
        +id() UUID
        +name() String
        +email() String
    }
    class BookingUser {
        <<record>>
        +id() UUID
        +name() String
        +email() String
    }
    class Equipment {
        <<record>>
        +id() UUID
        +name() String
    }
    class Classroom {
        <<record>>
        +id() UUID
        +name() String
        +seatingCapacity() int
        +equipment() Set~Equipment~
        +accessible() boolean
        +meetsRequirements(RoomRequirements) boolean
    }
    class RoomRequirements {
        <<record>>
        +requiredCapacity() int
        +requiredEquipment() Set~Equipment~
        +accessibilityRequired() boolean
    }
    class Booking {
        <<record>>
        +id() UUID
        +customerId() UUID
        +bookingUserId() UUID
        +classroomId() UUID
        +startsAt() OffsetDateTime
        +endsAt() OffsetDateTime
        +comments() String
        +overlaps(OffsetDateTime, OffsetDateTime) boolean
    }
    class BookingRequest {
        <<record>>
        +customerId() UUID
        +bookingUserName() String
        +bookingUserEmail() String
        +classroomId() UUID
        +startsAt() OffsetDateTime
        +endsAt() OffsetDateTime
        +requirements() RoomRequirements
        +comments() String
    }
    Customer <|.. CompanyCustomer
    Customer <|.. IndividualCustomer
    Classroom "0..*" o-- "0..*" Equipment : contains
    RoomRequirements --> Equipment : requires
    BookingRequest --> RoomRequirements
    Customer "1" <-- "0..*" Booking : customerId
    BookingUser "1" <-- "0..*" Booking : bookingUserId
    Classroom "1" <-- "0..*" Booking : classroomId
```

`Customer` is a sealed interface permitting `CompanyCustomer` and `IndividualCustomer`. Both implement the same identity/contact contract and can be used polymorphically through that interface. Equipment is a database-backed record, not an enum; the starter catalog contains `PROJECTOR` and `WHITEBOARD`. Classroom and requirement constructors copy equipment into immutable sets. Validation is split between constructors, application services, and database constraints; customer registration validates names and emails in `CustomerService`.

### Extending the equipment catalog — future feature

The catalog is read from the `equipment` table, so new equipment types can be introduced as data without adding enum constants or changing the domain classes. The planned **Add equipment** form will accept one name, validate and normalize it, reject duplicate names, and save a new equipment record through an application service and JDBC repository. It will then refresh the existing classroom and booking equipment suggestions.

Adding a catalog entry does not assign that equipment to every room. Users will select it when creating or editing a classroom; availability searches and booking validation will use the saved classroom-equipment relationships. This is a documented future feature; the current web app only lists and selects existing catalog entries. See the [future equipment feature](spring-boot-migration-plan.md#future-feature--add-equipment-through-the-web-ui).

## Services, controllers, and persistence

The diagram shows the booking/search/schedule paths and the customer/classroom repository contracts. `Main` supplies concrete repositories and services. Customer and classroom console controllers follow the same delegation pattern.

```mermaid
classDiagram
    class ConsoleMenu {
        +run() void
    }
    class ConsoleView
    class BookingTimeFormat {
        <<utility>>
        ~parse(String) OffsetDateTime
        ~format(OffsetDateTime) String
    }
    class BookingController {
        +createBooking(String, String, String, String, String, String, int, String, boolean, String) Booking
    }
    class RoomSearchController {
        +findAvailableRooms(String, String, int, String, boolean) List~Classroom~
    }
    class BookingScheduleController {
        +allUpcoming() List~Booking~
        +upcomingByClassroom(UUID) List~Booking~
        +upcomingByCustomer(UUID) List~Booking~
    }
    class BookingService {
        +createBooking(BookingRequest) Booking
    }
    class BookingScheduleService {
        +allUpcoming() List~Booking~
        +upcomingByClassroom(UUID) List~Booking~
        +upcomingByCustomer(UUID) List~Booking~
    }
    class RoomSearchService {
        +findAvailableRooms(RoomRequirements, OffsetDateTime, OffsetDateTime) List~Classroom~
    }
    class CustomerService {
        +registerCompany(String, String) Customer
        +registerIndividual(String, String) Customer
        +findAllCustomers() List~Customer~
    }
    class CustomerRepository {
        <<interface>>
        +save(Customer) Customer
        +findById(UUID) Optional~Customer~
        +findAll() List~Customer~
        +update(Customer) void
        +deleteById(UUID) void
    }
    class ClassroomRepository {
        <<interface>>
        +save(Classroom) Classroom
        +findById(UUID) Optional~Classroom~
        +findAll() List~Classroom~
        +update(Classroom) void
        +deleteById(UUID) void
    }
    class BookingRepository {
        <<interface>>
        +save(Booking, BookingUser) Booking
        +findById(UUID) Optional~Booking~
        +findOverlapping(UUID, OffsetDateTime, OffsetDateTime) List~Booking~
    }
    class BookingScheduleRepository {
        <<interface>>
        +findAllUpcoming(OffsetDateTime) List~Booking~
        +findUpcomingByClassroom(UUID, OffsetDateTime) List~Booking~
        +findUpcomingByCustomer(UUID, OffsetDateTime) List~Booking~
    }
    class BookingAvailabilityRepository {
        <<interface>>
        +findOverlapping(OffsetDateTime, OffsetDateTime) List~Booking~
    }
    class BookingUserRepository {
        <<interface>>
        +save(BookingUser) BookingUser
        +findById(UUID) Optional~BookingUser~
        +findByEmail(String) Optional~BookingUser~
    }
    class JdbcBookingRepository
    class JdbcBookingAvailabilityRepository
    class JdbcBookingUserRepository
    class JdbcCustomerRepository
    class JdbcClassroomRepository
    ConsoleMenu --> ConsoleView
    ConsoleMenu --> BookingController
    ConsoleMenu --> RoomSearchController
    ConsoleMenu --> BookingScheduleController
    BookingController --> BookingService
    BookingController --> BookingTimeFormat
    RoomSearchController --> BookingTimeFormat
    ConsoleView --> BookingTimeFormat
    RoomSearchController --> RoomSearchService
    BookingScheduleController --> BookingScheduleService
    BookingService --> BookingRepository
    BookingService --> BookingUserRepository
    BookingService --> CustomerRepository
    BookingService --> ClassroomRepository
    BookingScheduleService --> BookingScheduleRepository
    RoomSearchService --> ClassroomRepository
    RoomSearchService --> BookingAvailabilityRepository
    CustomerService --> CustomerRepository
    JdbcBookingRepository ..|> BookingRepository
    JdbcBookingRepository ..|> BookingScheduleRepository
    JdbcBookingAvailabilityRepository ..|> BookingAvailabilityRepository
    JdbcBookingUserRepository ..|> BookingUserRepository
    JdbcCustomerRepository ..|> CustomerRepository
    JdbcClassroomRepository ..|> ClassroomRepository
```

`BookingRepository` and `BookingScheduleRepository` are separate ports. A single `JdbcBookingRepository` implements both, sharing its row mapping and query helper. Its shared upcoming-query helper binds the cutoff and optional scope ID. Classroom/customer filters execute in PostgreSQL before rows are transferred. `BookingScheduleService` owns the clock, inclusive cutoff validation, and chronological ordering with streams; controllers delegate to that service.

## Booking creation flow

```mermaid
sequenceDiagram
    actor Operator
    participant Menu as ConsoleMenu / ConsoleView
    participant SearchController as RoomSearchController
    participant Search as RoomSearchService
    participant Availability as BookingAvailabilityRepository
    participant Controller as BookingController
    participant Service as BookingService
    participant Customers as CustomerRepository
    participant Rooms as ClassroomRepository
    participant Users as BookingUserRepository
    participant Bookings as JdbcBookingRepository
    Operator->>Menu: Select customer; enter booking user, time, requirements
    Menu->>SearchController: findAvailableRooms(console input)
    SearchController->>Search: findAvailableRooms(requirements, start, end)
    Search->>Rooms: findAll()
    Search->>Availability: findOverlapping(start, end)
    Search-->>Menu: Matching available rooms
    Operator->>Menu: Select classroom and enter optional comments
    Menu->>Controller: createBooking(console input)
    Controller->>Service: createBooking(BookingRequest)
    Service->>Customers: findById(customerId)
    Service->>Rooms: findById(classroomId)
    Service->>Service: Validate classroom requirements
    Service->>Bookings: findOverlapping(classroomId, start, end)
    Service->>Users: findByEmail(bookingUserEmail)
    Service->>Bookings: save(booking, bookingUser)
    Bookings->>Bookings: Transaction: recheck conflicts, find/create user, insert booking
    Note over Bookings: PostgreSQL exclusion constraint protects concurrent inserts
    Bookings-->>Service: Saved booking
    Service-->>Menu: Booking confirmation
```

Input and persistence failures return through the console error handler. Failed writes roll back their transaction. Optional comments are normalized to null when blank; creating a booking does not require comments. Booking users are reused by email or created during the booking transaction.

## Upcoming schedule flow and collections

1. The menu selects all bookings, a classroom, or a customer.
2. `BookingScheduleController` delegates to `BookingScheduleService`.
3. The service reads its injected `Clock` and calls the matching repository method: `findAllUpcoming`, `findUpcomingByClassroom`, or `findUpcomingByCustomer`.
4. The shared JDBC helper executes `WHERE starts_at >= ?` plus a bound classroom/customer predicate for scoped requests. Only matching rows cross the database boundary. Bookings starting exactly at the cutoff are included; in-progress bookings are excluded once their start is before the cutoff.
5. The service rechecks the inclusive start cutoff with `Stream.filter`, sorts by start **instant** and then booking UUID text with `Stream.sorted`, and returns an unmodifiable list with `Stream.toList`. This retains the requested Java filtering/sorting example without fetching unrelated scope data.
6. The view displays the ordered bookings in `Europe/Stockholm` local time as `YYYY-MM-DD HH:MM`, without seconds.

Queries do not load past bookings or depend on database row ordering. Scoped queries use the existing `(classroom_id, starts_at)` and `(customer_id, starts_at)` indexes where appropriate; a `starts_at` index also supports the all-upcoming cutoff query. The full-system action still returns every upcoming booking, including bookings more than a year away. Pagination could be introduced as a separate feature for a much larger dataset; this change does not silently truncate the required schedule view.

Room search separately uses streams to filter classroom capacity, equipment inclusion, accessibility, and the absence of conflicting bookings, then sorts rooms by name. Equipment uses sets; query results use lists.

## Console time format

Booking and search inputs select a date (`today` explicitly or `YYYY-MM-DD`) and then start and end times (`H:MM` or `HH:MM`). Today is resolved in `Europe/Stockholm`, and the draft retains that date when revisiting fields. Both times share the selected date; the end must be later than the start. `BookingTimeFormat` is a shared console adapter: both controllers use its strict parser, and `ConsoleView` uses its formatter. It converts valid local input to `OffsetDateTime`, selecting the applicable winter/summer offset, and converts stored instants back to `Europe/Stockholm` local time for display. No database migration is needed.

Invalid calendar dates, seconds, and explicit offsets are rejected. When clocks move forward, some local times do not exist; when they move back, some occur twice. Because minute-only input cannot distinguish those repeated instants, the parser rejects both cases with an explanatory message instead of silently shifting or choosing an offset. Valid times on either side of the transition retain their actual elapsed duration. Existing stored sub-minute precision is preserved internally; console output shows minutes.

## SQL/JDBC and business rules

The schema contains `customers`, `booking_users`, `classrooms`, `equipment`, `classroom_equipment`, `bookings`, and the seed-tracking table `applied_database_seeds`. Customers store a type, display name, email, and an optional phone column; company registration numbers and separate first/last-name columns are not implemented or required by the scenario.

Booking times use Java `OffsetDateTime` and PostgreSQL `TIMESTAMPTZ`. Foreign keys connect each booking to exactly one customer, booking user, and classroom. The classroom-equipment join table models shared equipment types. The exclusion constraint uses half-open intervals `[start, end)`: overlapping reservations are rejected, while adjacent reservations are allowed.

JDBC implementations use prepared statements and try-with-resources. Booking writes use transactions and translate SQL failures into application exceptions. Customer and classroom repositories demonstrate insert, update, delete, and retrieval. The application does not impose a fixed classroom-count limit or extra policies for cancellation, recurrence, authentication, or booking time windows.

`DatabaseManager` is the singleton configuration/connection factory, not a shared live connection. It opens a fresh JDBC connection for each operation or transaction. PostgreSQL 17 and the PostgreSQL JDBC driver are the chosen database stack; there is no outstanding database-selection decision.

## Verification

Run `bash scripts/verify-db.sh` with Java 25, Maven, Docker, and Docker Compose installed. It starts a containerized PostgreSQL test database and runs the complete test suite with the unchanged 90% line-coverage gate. Service tests exercise scoped repository routing, stream cutoff filtering, mixed offsets, stable tie ordering, and empty results. Integration tests check repository-level scope isolation, cutoff boundaries, distant future bookings, persistence, constraints, and all three console schedule views.

Valid test fixtures use minute precision without seconds: console input selects a date followed by start and end times on that date, while domain/JDBC fixtures retain full timestamps and their timezone offset. Console tests also check the `Europe/Stockholm` input prompts. Deliberate second/sub-second values are limited to rejection, cutoff-boundary, and display-precision tests; database precision is preserved.
