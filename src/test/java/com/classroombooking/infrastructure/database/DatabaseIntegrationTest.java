package com.classroombooking.infrastructure.database;

import com.classroombooking.Main;
import com.classroombooking.application.booking.BookingDuplicateException;
import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.booking.BookingScheduleService;
import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.application.roomsearch.RoomSearchService;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingRequest;
import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.CompanyCustomer;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.domain.model.IndividualCustomer;
import com.classroombooking.domain.repository.BookingUserRepository;
import com.classroombooking.domain.repository.CustomerRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingUserRepository;
import com.classroombooking.infrastructure.persistence.JdbcClassroomRepository;
import com.classroombooking.infrastructure.persistence.JdbcCustomerRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingAvailabilityRepository;
import com.classroombooking.infrastructure.persistence.JdbcEquipmentRepository;
import com.classroombooking.presentation.console.BookingScheduleController;
import com.classroombooking.presentation.console.ConsoleMenu;
import com.classroombooking.presentation.console.ClassroomController;
import com.classroombooking.presentation.console.CustomerController;
import com.classroombooking.presentation.console.RoomSearchController;
import com.classroombooking.presentation.console.ConsoleView;
import com.classroombooking.presentation.console.BookingController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class DatabaseIntegrationTest {
    @Test
    void schemaInitializationIsRepeatableAndSeedsTwentyClassrooms() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        assertSame(databaseManager, DatabaseManager.getInstance());
        DatabaseInitializer initializer = new DatabaseInitializer(databaseManager);

        initializer.initialize();
        initializer.initialize();
        InputStream originalInput = System.in;
        PrintStream originalOutput = System.out;
        PrintStream originalError = System.err;
        ByteArrayOutputStream outputBytes = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(outputBytes, true, StandardCharsets.UTF_8);
             PrintStream error = new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8)) {
            System.setIn(new ByteArrayInputStream("0\n".getBytes(StandardCharsets.UTF_8)));
            System.setOut(output);
            System.setErr(error);
            Main.main(new String[0]);
        } finally {
            System.setIn(originalInput);
            System.setOut(originalOutput);
            System.setErr(originalError);
        }
        assertTrue(outputBytes.toString(StandardCharsets.UTF_8)
                .contains("Classroom Rental App database is ready."));

        try (Connection first = databaseManager.openConnection();
             Connection second = databaseManager.openConnection()) {
            assertNotSame(first, second);
        }

        try (Connection connection = databaseManager.openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT count(*) FROM classrooms")) {
            resultSet.next();
            assertEquals(20, resultSet.getInt(1));
        }

        try (Connection connection = databaseManager.openConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("SELECT count(*) FROM classroom_equipment")) {
            resultSet.next();
            assertEquals(31, resultSet.getInt(1));
        }
    }

    @Test
    void relationalConstraintsLinkBookingsAndRejectOverlappingRoomTimes() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();

        UUID customerId = UUID.randomUUID();
        UUID bookingUserId = UUID.randomUUID();
        UUID firstBookingId = UUID.randomUUID();
        UUID secondBookingId = UUID.randomUUID();
        try (Connection connection = databaseManager.openConnection()) {
            connection.setAutoCommit(false);
            try {
                insertCustomer(connection, customerId);
                insertBookingUser(connection, bookingUserId);
                UUID classroomId = findFirstClassroomId(connection);
                insertBooking(connection, firstBookingId, customerId, bookingUserId, classroomId,
                        OffsetDateTime.parse("2026-12-01T09:00Z"),
                        OffsetDateTime.parse("2026-12-01T10:00Z"));

                SQLException conflict = assertThrows(SQLException.class,
                        () -> insertBooking(connection, secondBookingId, customerId, bookingUserId,
                                classroomId,
                                OffsetDateTime.parse("2026-12-01T09:30Z"),
                                OffsetDateTime.parse("2026-12-01T10:30Z")));
                assertEquals("23P01", conflict.getSQLState());
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void rejectsDuplicateCustomerEmails() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();

        try (Connection connection = databaseManager.openConnection()) {
            connection.setAutoCommit(false);
            try {
                String email = "duplicate-" + UUID.randomUUID() + "@example.test";
                insertCustomer(connection, UUID.randomUUID(), email);
                SQLException duplicate = assertThrows(SQLException.class,
                        () -> insertCustomer(connection, UUID.randomUUID(), email));
                assertEquals("23505", duplicate.getSQLState());
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void customerRepositoryReturnsSafeMessageForDuplicateEmail() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();
        CustomerRepository repository = new JdbcCustomerRepository(databaseManager);
        String email = "safe-error-" + UUID.randomUUID() + "@example.test";
        Customer customer = new CompanyCustomer(UUID.randomUUID(), "Example Customer", email);

        repository.save(customer);
        try {
            IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                    () -> repository.save(new IndividualCustomer(UUID.randomUUID(),
                            "Duplicate Customer", email)));

            assertEquals("An account with that email already exists.", exception.getMessage());
            assertTrue(exception.getCause() instanceof SQLException);
            assertTrue(!exception.getMessage().contains("customers_email_key"));
        } finally {
            repository.deleteById(customer.id());
        }
    }

    @Test
    void rejectsDuplicateBookingUserEmails() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();

        try (Connection connection = databaseManager.openConnection()) {
            connection.setAutoCommit(false);
            try {
                String email = "duplicate-" + UUID.randomUUID() + "@example.test";
                insertBookingUser(connection, UUID.randomUUID(), email);
                SQLException duplicate = assertThrows(SQLException.class,
                        () -> insertBookingUser(connection, UUID.randomUUID(), email));
                assertEquals("23505", duplicate.getSQLState());
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void updatingCustomerToAnExistingEmailIsRejectedWithoutChangingEitherCustomer() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();
        CustomerRepository repository = new JdbcCustomerRepository(databaseManager);
        String suffix = UUID.randomUUID().toString();
        Customer alice = new IndividualCustomer(UUID.randomUUID(), "Alice", "alice-" + suffix + "@example.test");
        Customer bob = new IndividualCustomer(UUID.randomUUID(), "Bob", "bob-" + suffix + "@example.test");
        Customer savedAlice = repository.save(alice);
        try {
            Customer savedBob = repository.save(bob);
            IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                    () -> repository.update(new IndividualCustomer(bob.id(), "Bob updated", alice.email())));

            assertEquals("An account with that email already exists.", error.getMessage());
            assertEquals("23505", assertInstanceOf(SQLException.class, error.getCause()).getSQLState());
            assertEquals(savedAlice, repository.findById(alice.id()).orElseThrow());
            assertEquals(savedBob, repository.findById(bob.id()).orElseThrow());
        } finally {
            repository.deleteById(bob.id());
            repository.deleteById(alice.id());
        }
    }

    @Test
    void updatingAnUnknownCustomerReportsAClientError() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();
        CustomerRepository repository = new JdbcCustomerRepository(databaseManager);
        Customer missing = new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test");

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> repository.update(missing));

        assertEquals("Customer was not found.", error.getMessage());
        assertTrue(repository.findById(missing.id()).isEmpty());
    }

    @Test
    void customerRegistrationLoadsUpdatesAndDeletesBothCustomerTypes() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();
        CustomerRepository repository = new JdbcCustomerRepository(databaseManager);
        CustomerService service = new CustomerService(repository);
        int existingCustomerCount = repository.findAll().size();
        String suffix = UUID.randomUUID().toString();

        Customer company = service.registerCompany("Acme Ltd", "acme-" + suffix + "@example.test");
        Customer individual = null;
        try {
            individual = service.registerIndividual("Alex Customer", "alex-" + suffix + "@example.test");

            assertInstanceOf(CompanyCustomer.class, repository.findById(company.id()).orElseThrow());
            assertInstanceOf(IndividualCustomer.class, repository.findById(individual.id()).orElseThrow());
            assertEquals(existingCustomerCount + 2, service.findAllCustomers().size());

            Customer updatedCompany = new CompanyCustomer(company.id(), "Acme Training Ltd",
                    "training-" + suffix + "@acme.example.test", company.customerNumber());
            repository.update(updatedCompany);
            assertEquals(updatedCompany, repository.findById(company.id()).orElseThrow());

            repository.deleteById(individual.id());
            assertTrue(repository.findById(individual.id()).isEmpty());
            individual = null;
        } finally {
            if (individual != null) {
                repository.deleteById(individual.id());
            }
            repository.deleteById(company.id());
        }
    }

    @Test
    void consoleCustomerRegistrationPersistsAndDisplaysCompanyAndIndividual() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();

        CustomerRepository repository = new JdbcCustomerRepository(databaseManager);
        CustomerController controller = new CustomerController(new CustomerService(repository));
        RoomSearchService roomSearchService = new RoomSearchService(
                new JdbcClassroomRepository(databaseManager),
                new JdbcBookingAvailabilityRepository(databaseManager));
        RoomSearchController roomSearchController = new RoomSearchController(roomSearchService,
                new JdbcEquipmentRepository(databaseManager));
        String suffix = UUID.randomUUID().toString();
        String companyEmail = "console-company-" + suffix + "@example.test";
        String individualEmail = "console-individual-" + suffix + "@example.test";
        String menuInput = "1\n1\nConsole Company\n" + companyEmail + "\n"
                + "1\n2\nConsole Individual\n" + individualEmail + "\n2\n0\n";
        ByteArrayOutputStream outputBytes = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(outputBytes, true, StandardCharsets.UTF_8)) {
            ConsoleView view = new ConsoleView(
                    new ByteArrayInputStream(menuInput.getBytes(StandardCharsets.UTF_8)), output);
            new ConsoleMenu(createClassroomController(databaseManager), controller,
                    roomSearchController, createBookingController(databaseManager), view).run();
        }

        try {
            List<Customer> persistedCustomers = new JdbcCustomerRepository(databaseManager).findAll()
                    .stream()
                    .filter(customer -> customer.email().equals(companyEmail)
                            || customer.email().equals(individualEmail))
                    .toList();

            assertEquals(2, persistedCustomers.size());
            assertTrue(persistedCustomers.stream().anyMatch(CompanyCustomer.class::isInstance));
            assertTrue(persistedCustomers.stream().anyMatch(IndividualCustomer.class::isInstance));
            assertTrue(outputBytes.toString(StandardCharsets.UTF_8).contains(companyEmail));
            assertTrue(outputBytes.toString(StandardCharsets.UTF_8).contains(individualEmail));
        } finally {
            new JdbcCustomerRepository(databaseManager).findAll().stream()
                    .filter(customer -> customer.email().equals(companyEmail)
                            || customer.email().equals(individualEmail))
                    .forEach(customer -> repository.deleteById(customer.id()));
        }
    }

    @Test
    void bookingViewsShowUpcomingBookingsInOrderWithTheRequestedScope() throws Exception {
        DatabaseManager database = DatabaseManager.getInstance();
        new DatabaseInitializer(database).initialize();
        var classrooms = new JdbcClassroomRepository(database);
        UUID room = UUID.randomUUID();
        UUID otherRoom = UUID.randomUUID();
        UUID customer = UUID.randomUUID();
        UUID otherCustomer = UUID.randomUUID();
        UUID bookingUser = UUID.randomUUID();
        UUID firstClassroomBookingId = UUID.randomUUID();
        UUID lastClassroomBookingId = UUID.randomUUID();
        UUID firstCustomerBookingId = UUID.randomUUID();
        UUID pastBookingId = UUID.randomUUID();
        UUID otherBookingId = UUID.randomUUID();
        OffsetDateTime cutoff = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
        OffsetDateTime tomorrow = cutoff.plusDays(1);

        try (Connection connection = database.openConnection()) {
            classrooms.save(new Classroom(room, "Schedule room " + room, 10, Set.of(), false));
            classrooms.save(new Classroom(otherRoom, "Schedule room " + otherRoom, 10, Set.of(), false));
            try {
                insertCustomer(connection, customer);
                insertCustomer(connection, otherCustomer);
                insertBookingUser(connection, bookingUser);
                insertBooking(connection, lastClassroomBookingId, customer, bookingUser, room,
                        tomorrow.plusHours(2), tomorrow.plusHours(3));
                insertBooking(connection, firstClassroomBookingId, otherCustomer, bookingUser, room,
                        tomorrow, tomorrow.plusHours(1));
                insertBooking(connection, firstCustomerBookingId, customer, bookingUser, otherRoom,
                        tomorrow.plusMinutes(30), tomorrow.plusHours(1));
                insertBooking(connection, pastBookingId, customer, bookingUser, room,
                        cutoff.minusDays(1), cutoff.minusHours(1));
                insertBooking(connection, otherBookingId, otherCustomer, bookingUser, otherRoom,
                        tomorrow.plusYears(2), tomorrow.plusYears(2).plusHours(1));

                var repository = new JdbcBookingRepository(database);
                var schedule = new BookingScheduleService(repository, Clock.fixed(tomorrow.toInstant(), ZoneOffset.UTC));
                assertEquals(List.of(firstClassroomBookingId, lastClassroomBookingId),
                        schedule.upcomingByClassroom(room).stream().map(Booking::id).toList());
                assertEquals(List.of(firstCustomerBookingId, lastClassroomBookingId),
                        schedule.upcomingByCustomer(customer).stream().map(Booking::id).toList());
                assertEquals(List.of(), schedule.upcomingByClassroom(UUID.randomUUID()));

                List<UUID> expected = List.of(firstClassroomBookingId, firstCustomerBookingId,
                        lastClassroomBookingId, otherBookingId);
                assertEquals(expected, schedule.allUpcoming().stream()
                        .filter(booking -> booking.bookingUserId().equals(bookingUser)).map(Booking::id).toList());
                // Assert the repository itself returns only matching rows, before service processing.
                assertEquals(Set.of(firstClassroomBookingId, lastClassroomBookingId), Set.copyOf(repository
                        .findUpcomingByClassroom(room, tomorrow).stream().map(Booking::id).toList()));
                assertEquals(Set.of(firstCustomerBookingId, lastClassroomBookingId), Set.copyOf(repository
                        .findUpcomingByCustomer(customer, tomorrow).stream().map(Booking::id).toList()));
                assertEquals(List.of(), repository.findUpcomingByClassroom(UUID.randomUUID(), tomorrow));
                assertEquals(List.of(), repository.findUpcomingByCustomer(UUID.randomUUID(), tomorrow));
                // The full-system view still includes a reservation more than one year away.
                assertTrue(schedule.allUpcoming().stream().anyMatch(booking -> booking.id().equals(otherBookingId)));
                // Include starts exactly at the cutoff; exclude them immediately after it.
                assertTrue(repository.findAllUpcoming(tomorrow).stream()
                        .anyMatch(booking -> booking.id().equals(firstClassroomBookingId)));
                assertTrue(repository.findAllUpcoming(tomorrow.plusNanos(1_000)).stream()
                        .noneMatch(booking -> booking.id().equals(firstClassroomBookingId)
                                || booking.id().equals(pastBookingId)));

                String allUpcoming = runConsole("10\n0\n");
                int previousPosition = -1;
                for (UUID id : expected) {
                    int position = allUpcoming.indexOf(id.toString());
                    assertTrue(position > previousPosition, allUpcoming);
                    previousPosition = position;
                }
                assertTrue(!allUpcoming.contains(pastBookingId.toString()), allUpcoming);

                var scheduleOnlyOutput = new ByteArrayOutputStream();
                try (var output = new PrintStream(scheduleOnlyOutput, true, StandardCharsets.UTF_8)) {
                    var view = new ConsoleView(
                            new ByteArrayInputStream("11\n10\n0\n".getBytes(StandardCharsets.UTF_8)), output);
                    var customers = new CustomerController(new CustomerService(new JdbcCustomerRepository(database)));
                    var schedules = new BookingScheduleController(new BookingScheduleService(
                            repository, Clock.fixed(cutoff.toInstant(), ZoneOffset.UTC)));
                    new ConsoleMenu(null, customers, null, schedules, view).run();
                }
                String scheduleOnly = scheduleOnlyOutput.toString(StandardCharsets.UTF_8);
                assertTrue(scheduleOnly.contains("Choose one of the listed menu options."), scheduleOnly);
                assertTrue(scheduleOnly.contains("10. View all upcoming bookings"), scheduleOnly);
                assertTrue(!scheduleOnly.contains("11. Create booking"), scheduleOnly);
                assertBookingOutput(scheduleOnly, firstClassroomBookingId, otherBookingId, pastBookingId);
                assertBookingOutput(runScheduleOption(8, room), firstClassroomBookingId,
                        lastClassroomBookingId, firstCustomerBookingId, pastBookingId, otherBookingId);
                assertBookingOutput(runScheduleOption(9, customer), firstCustomerBookingId,
                        lastClassroomBookingId, firstClassroomBookingId, pastBookingId, otherBookingId);
                assertTrue(runConsole("8\n999999\n0\n0\n")
                        .contains("Choose one of the listed classrooms."));
            } finally {
                executeDelete(connection, "DELETE FROM bookings WHERE booking_user_id = ?", bookingUser);
                executeDelete(connection, "DELETE FROM booking_users WHERE booking_user_id = ?", bookingUser);
                executeDelete(connection, "DELETE FROM customers WHERE customer_id = ?", customer);
                executeDelete(connection, "DELETE FROM customers WHERE customer_id = ?", otherCustomer);
                classrooms.deleteById(room);
                classrooms.deleteById(otherRoom);
            }
        }
    }

    private String runScheduleOption(int option, UUID selection) {
        if (option == 8) {
            var classrooms = new JdbcClassroomRepository(DatabaseManager.getInstance()).findAll();
            int number = java.util.stream.IntStream.range(0, classrooms.size())
                    .filter(index -> classrooms.get(index).id().equals(selection))
                    .findFirst().orElseThrow() + 1;
            return runConsole(option + "\n" + number + "\n0\n");
        }
        return runConsole(option + "\n" + selection + "\n0\n");
    }

    private String runConsole(String commands) {
        var input = new ByteArrayInputStream(commands.getBytes(StandardCharsets.UTF_8));
        var output = new ByteArrayOutputStream();
        var errors = new ByteArrayOutputStream();
        try (var capture = new PrintStream(output, true, StandardCharsets.UTF_8);
             var error = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            assertEquals(0, Main.run(input, capture, error), () -> errors.toString(StandardCharsets.UTF_8));
        }
        return output.toString(StandardCharsets.UTF_8);
    }

    private void assertBookingOutput(String output, UUID first, UUID second, UUID... excluded) {
        int firstPosition = output.indexOf(first.toString());
        assertTrue(firstPosition >= 0 && output.indexOf(second.toString()) > firstPosition, output);
        for (UUID id : excluded) {
            assertTrue(!output.contains(id.toString()), output);
        }
    }

    private void executeDelete(Connection connection, String sql, UUID id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id);
            statement.executeUpdate();
        }
    }

    @Test
    void consoleRoomSearchFiltersByRoomRequirementsAndOverlappingBookings() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();

        UUID customerId = UUID.randomUUID();
        UUID bookingUserId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        try {
            try (Connection connection = databaseManager.openConnection()) {
                insertCustomer(connection, customerId);
                insertBookingUser(connection, bookingUserId);
                UUID classroomId = findClassroomId(connection, "Training Room 05");
                insertBooking(connection, bookingId, customerId, bookingUserId, classroomId,
                        OffsetDateTime.parse("2026-12-02T09:00Z"),
                        OffsetDateTime.parse("2026-12-02T10:00Z"));
            }

            RoomSearchService roomSearchService = new RoomSearchService(
                    new JdbcClassroomRepository(databaseManager),
                    new JdbcBookingAvailabilityRepository(databaseManager));
            RoomSearchController roomSearchController = new RoomSearchController(roomSearchService,
                    new JdbcEquipmentRepository(databaseManager));
            CustomerController customerController = new CustomerController(
                    new CustomerService(new JdbcCustomerRepository(databaseManager)));
            String input = "7\n2026-12-02\n10:30\n11:30\n"
                    + "20\nPROJECTOR\ny\n0\n";
            ByteArrayOutputStream outputBytes = new ByteArrayOutputStream();
            try (PrintStream output = new PrintStream(outputBytes, true, StandardCharsets.UTF_8)) {
                ConsoleView view = new ConsoleView(
                        new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), output);
                new ConsoleMenu(createClassroomController(databaseManager), customerController,
                        roomSearchController, createBookingController(databaseManager), view).run();
            }

            String result = outputBytes.toString(StandardCharsets.UTF_8);
            assertTrue(result.contains("Training Room 07"));
            assertTrue(!result.contains("Training Room 05"));
        } finally {
            deleteBookingFixtures(databaseManager, bookingId, bookingUserId, customerId);
        }
    }

    @Test
    void consoleBookingPersistsAssociationsCommentsAndRejectsConflicts() throws Exception {
        DatabaseManager databaseManager = DatabaseManager.getInstance();
        new DatabaseInitializer(databaseManager).initialize();
        JdbcCustomerRepository customers = new JdbcCustomerRepository(databaseManager);
        JdbcClassroomRepository classrooms = new JdbcClassroomRepository(databaseManager);
        JdbcEquipmentRepository equipmentRepository = new JdbcEquipmentRepository(databaseManager);
        RoomRequirementsFactory requirementsFactory = new RoomRequirementsFactory(equipmentRepository);
        JdbcBookingRepository bookings = new JdbcBookingRepository(databaseManager);
        BookingScheduleService schedule = new BookingScheduleService(bookings,
                Clock.fixed(OffsetDateTime.parse("2026-12-02T00:00Z").toInstant(), ZoneOffset.UTC));
        BookingUserRepository bookingUsers = new JdbcBookingUserRepository(databaseManager);

        String suffix = UUID.randomUUID().toString();
        Customer customer = customers.save(new CompanyCustomer(UUID.randomUUID(),
                "Booking E2E " + suffix, "booking-e2e-" + suffix + "@example.test"));
        Classroom room = classrooms.findAll().stream()
                .filter(classroom -> classroom.name().equals("Training Room 07"))
                .findFirst().orElseThrow();
        OffsetDateTime startsAt = OffsetDateTime.parse("2026-12-03T09:00Z");
        OffsetDateTime endsAt = OffsetDateTime.parse("2026-12-03T10:00Z");
        String bookingUserEmail = "booking-user-" + suffix + "@example.test";
        BookingService service = new BookingService(bookings, bookingUsers, classrooms, customers,
                    Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        BookingController bookingController = new BookingController(service, requirementsFactory);
        RoomSearchController searchController = new RoomSearchController(
                new RoomSearchService(classrooms, new JdbcBookingAvailabilityRepository(databaseManager)),
                requirementsFactory);
        ClassroomController classroomController = createClassroomController(databaseManager);
        CustomerController customerController = new CustomerController(new CustomerService(customers));
        var availableRooms = searchController.findAvailableRooms(
                "2026-12-03 10:00", "2026-12-03 11:00", 20, "PROJECTOR", true);
        int roomNumber = availableRooms.indexOf(room) + 1;
        assertTrue(roomNumber > 0);
        String input = "11\n" + customer.email() + "\nBooking Operator\n" + bookingUserEmail + "\n"
                + "2026-12-03\n10:00\n11:00\n20\nPROJECTOR\ny\n" + roomNumber
                + "\nAllergy: peanuts\n0\n";
        ByteArrayOutputStream outputBytes = new ByteArrayOutputStream();

        try {
            try (PrintStream output = new PrintStream(outputBytes, true, StandardCharsets.UTF_8)) {
                ConsoleView view = new ConsoleView(
                        new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)), output);
                new ConsoleMenu(classroomController, customerController, searchController,
                        bookingController, view).run();
            }

            List<Booking> customerBookings = schedule.upcomingByCustomer(customer.id());
            assertEquals(1, customerBookings.size());
            Booking savedBooking = customerBookings.getFirst();
            assertEquals(customer.id(), savedBooking.customerId());
            assertEquals(room.id(), savedBooking.classroomId());
            assertEquals(startsAt, savedBooking.startsAt());
            assertEquals(endsAt, savedBooking.endsAt());
            assertEquals("Allergy: peanuts", savedBooking.comments());
            assertEquals(savedBooking, bookings.findById(savedBooking.id()).orElseThrow());
            assertTrue(schedule.upcomingByClassroom(room.id())
                    .contains(savedBooking));
            assertTrue(schedule.allUpcoming().contains(savedBooking));

            BookingUser bookingUser = bookingUsers.findByEmail(bookingUserEmail).orElseThrow();
            assertEquals("Booking Operator", bookingUser.name());
            assertEquals(bookingUser.id(), savedBooking.bookingUserId());
            assertTrue(outputBytes.toString(StandardCharsets.UTF_8).contains("Booking created successfully."));

            BookingRequest conflictingRequest = new BookingRequest(customer.id(), "Booking Operator",
                    bookingUserEmail, room.id(), startsAt, endsAt,
                    requirementsFactory.create(20, "PROJECTOR", true), null);
            assertThrows(BookingDuplicateException.class,
                    () -> service.createBooking(conflictingRequest));

            BookingUser unusedBookingUser = new BookingUser(UUID.randomUUID(), "Unused Operator",
                    "unused-booking-user-" + suffix + "@example.test");
            Booking conflictingBooking = new Booking(UUID.randomUUID(), customer.id(),
                    unusedBookingUser.id(), room.id(), startsAt, endsAt, null);
            assertThrows(BookingDuplicateException.class,
                    () -> bookings.save(conflictingBooking, unusedBookingUser));
            assertTrue(bookingUsers.findByEmail(unusedBookingUser.email()).isEmpty());

            BookingRequest adjacentRequest = new BookingRequest(customer.id(), "Booking Operator",
                    bookingUserEmail, room.id(), endsAt, endsAt.plusHours(1),
                    requirementsFactory.create(20, "PROJECTOR", true), null);
            Booking adjacentBooking = service.createBooking(adjacentRequest);
            assertNull(bookings.findById(adjacentBooking.id()).orElseThrow().comments());
            assertEquals(bookingUser.id(), adjacentBooking.bookingUserId());
        } finally {
            deleteBookingFixturesForCustomer(databaseManager, customer.id(), bookingUserEmail);
        }
    }

    @Test
    void classroomLookupHelperReportsMissingSeededRoomClearly() throws Exception {
        new DatabaseInitializer(DatabaseManager.getInstance()).initialize();

        try (Connection connection = DatabaseManager.getInstance().openConnection()) {
            IllegalStateException exception = assertThrows(IllegalStateException.class,
                    () -> findClassroomId(connection, "Missing Training Room"));
            assertEquals("Classroom not found in seed data: Missing Training Room", exception.getMessage());
        }
    }

    private void insertCustomer(Connection connection, UUID customerId) throws SQLException {
        insertCustomer(connection, customerId, customerId + "@example.test");
    }

    private void insertCustomer(Connection connection, UUID customerId, String email)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO customers (customer_id, customer_type, display_name, email) "
                        + "VALUES (?, 'COMPANY', 'Integration Test Customer', ?)")) {
            statement.setObject(1, customerId);
            statement.setString(2, email);
            statement.executeUpdate();
        }
    }

    private void insertBookingUser(Connection connection, UUID bookingUserId) throws SQLException {
        insertBookingUser(connection, bookingUserId, bookingUserId + "@example.test");
    }

    private void insertBookingUser(Connection connection, UUID bookingUserId, String email)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO booking_users (booking_user_id, name, email) VALUES (?, ?, ?)")) {
            statement.setObject(1, bookingUserId);
            statement.setString(2, "Integration Test User");
            statement.setString(3, email);
            statement.executeUpdate();
        }
    }

    private UUID findFirstClassroomId(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(
                     "SELECT classroom_id FROM classrooms ORDER BY name LIMIT 1")) {
            resultSet.next();
            return resultSet.getObject(1, UUID.class);
        }
    }

    private ClassroomController createClassroomController(DatabaseManager databaseManager) {
        return new ClassroomController(new ClassroomService(
                new JdbcClassroomRepository(databaseManager),
                new JdbcEquipmentRepository(databaseManager)));
    }

    private BookingController createBookingController(DatabaseManager databaseManager) {
        JdbcCustomerRepository customers = new JdbcCustomerRepository(databaseManager);
        JdbcClassroomRepository classrooms = new JdbcClassroomRepository(databaseManager);
        JdbcEquipmentRepository equipment = new JdbcEquipmentRepository(databaseManager);
        RoomRequirementsFactory requirements = new RoomRequirementsFactory(equipment);
        BookingService service = new BookingService(new JdbcBookingRepository(databaseManager),
                new JdbcBookingUserRepository(databaseManager), classrooms, customers,
                    Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        return new BookingController(service, requirements);
    }

    private UUID findClassroomId(Connection connection, String classroomName) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT classroom_id FROM classrooms WHERE name = ?")) {
            statement.setString(1, classroomName);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new IllegalStateException("Classroom not found in seed data: " + classroomName);
                }
                return resultSet.getObject(1, UUID.class);
            }
        }
    }

    private void insertBooking(Connection connection, UUID bookingId, UUID customerId,
                               UUID bookingUserId, UUID classroomId, OffsetDateTime startsAt,
                               OffsetDateTime endsAt) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO bookings (booking_id, customer_id, booking_user_id, classroom_id, "
                        + "starts_at, ends_at) VALUES (?, ?, ?, ?, ?, ?)")) {
            statement.setObject(1, bookingId);
            statement.setObject(2, customerId);
            statement.setObject(3, bookingUserId);
            statement.setObject(4, classroomId);
            statement.setObject(5, startsAt);
            statement.setObject(6, endsAt);
            statement.executeUpdate();
        }
    }

    private void deleteBookingFixtures(DatabaseManager databaseManager, UUID bookingId,
                                       UUID bookingUserId, UUID customerId) throws SQLException {
        try (Connection connection = databaseManager.openConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM bookings WHERE booking_id = ?")) {
                statement.setObject(1, bookingId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM booking_users WHERE booking_user_id = ?")) {
                statement.setObject(1, bookingUserId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM customers WHERE customer_id = ?")) {
                statement.setObject(1, customerId);
                statement.executeUpdate();
            }
        }
    }

    private void deleteBookingFixturesForCustomer(DatabaseManager databaseManager, UUID customerId,
                                                   String bookingUserEmail) throws SQLException {
        try (Connection connection = databaseManager.openConnection()) {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM bookings WHERE customer_id = ?")) {
                statement.setObject(1, customerId);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM booking_users WHERE email = ?")) {
                statement.setString(1, bookingUserEmail);
                statement.executeUpdate();
            }
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM customers WHERE customer_id = ?")) {
                statement.setObject(1, customerId);
                statement.executeUpdate();
            }
        }
    }
}
