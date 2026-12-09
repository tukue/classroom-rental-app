package com.classroombooking.presentation.console;

import com.classroombooking.application.customer.CustomerService;
import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.roomsearch.RoomSearchService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.model.IndividualCustomer;
import com.classroombooking.domain.repository.BookingAvailabilityRepository;
import com.classroombooking.domain.repository.BookingRepository;
import com.classroombooking.domain.repository.BookingUserRepository;
import com.classroombooking.domain.repository.ClassroomRepository;
import com.classroombooking.domain.repository.CustomerRepository;
import com.classroombooking.domain.repository.EquipmentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.classroombooking.application.classroom.ClassroomNotFoundException;
import com.classroombooking.application.classroom.ClassroomInUseException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleMenuTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reportsClassroomFailuresAndKeepsMenuRunning(boolean hasBookings) {
        UUID roomId = UUID.randomUUID();
        ClassroomRepository rooms = mock(ClassroomRepository.class);
        RuntimeException failure = hasBookings ? new ClassroomInUseException() : new ClassroomNotFoundException();
        doThrow(failure).when(rooms).deleteById(roomId);
        var output = new ByteArrayOutputStream();
        var view = new ConsoleView(new ByteArrayInputStream(
                ("6\n" + roomId + "\n2\n0\n").getBytes(StandardCharsets.UTF_8)), new PrintStream(output));
        var classrooms = new ClassroomController(new ClassroomService(rooms, List::of));
        var customers = new CustomerController(new CustomerService(new TestCustomers()));

        new ConsoleMenu(classrooms, customers, null, (BookingScheduleController) null, view).run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains(failure.getMessage()));
        assertTrue(display.contains("No customers registered."));
        assertTrue(display.contains("Goodbye."));
        assertFalse(display.contains("Classroom deleted."));
    }

    @Test
    void completesCustomerBookingFlowThroughConsoleMenu() {
        Equipment projector = new Equipment(UUID.randomUUID(), "PROJECTOR");
        Classroom classroom = new Classroom(UUID.randomUUID(), "Training Room", 20,
                java.util.Set.of(projector), true);
        TestCustomers customers = new TestCustomers();
        Customer bookingCustomer = customers.save(new IndividualCustomer(UUID.randomUUID(),
                "Booking Customer", "booking.customer@example.test"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "1\n2\nAlex Customer\nalex.customer@example.test\n"
                + "11\n" + bookingCustomer.email() + "\nTest User\ntest.user@example.test\n"
                + "2026-12-02\n9:00\n9:30\n12\nPROJECTOR\ny\n"
                + "1\nTeam workshop\n0\n";
        ConsoleMenu menu = menu(input, output, customers, List.of(classroom), List.of(), List.of(projector));

        menu.run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Registered customer Alex Customer."));
        assertTrue(display.contains("Training Room | capacity: 20 | accessible: yes"));
        assertTrue(display.contains("Booking created successfully."));
        assertTrue(display.contains("Start time (Europe/Stockholm, H:MM or HH:MM)"));
        assertTrue(display.contains("End time (same day"));
        assertTrue(display.contains("Goodbye."));
        assertFalse(display.contains("Error:"));
        assertEquals(2, customers.findAll().size());
    }

    @Test
    void selectsCustomerByNameAndDisambiguatesWithoutExposingIds() {
        Customer first = new IndividualCustomer(UUID.randomUUID(), "Alex Smith", "alex.one@example.test");
        Customer second = new IndividualCustomer(UUID.randomUUID(), "Alex Jones", "alex.two@example.test");
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleView view = new ConsoleView(new ByteArrayInputStream(
                "\nunknown\n  ALEX  \n9\n2\n".getBytes(StandardCharsets.UTF_8)), new PrintStream(output));

        assertEquals(second, view.selectBookingCustomer(List.of(first, second)));
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("No matching customers"));
        assertTrue(display.contains("Choose one of the listed customers."));
        assertTrue(display.contains("1. Alex Smith | alex.one@example.test"));
        assertFalse(display.contains(first.id().toString()));
    }

    @Test
    void customerSelectionSupportsEmailNameCancellationAndEndOfInput() {
        Customer customer = new IndividualCustomer(UUID.randomUUID(), "Alex Smith", "alex@example.test");
        for (String query : List.of("  ALEX@EXAMPLE.TEST  \n", "smith\n")) {
            ConsoleView view = new ConsoleView(new ByteArrayInputStream(query.getBytes(StandardCharsets.UTF_8)),
                    new PrintStream(new ByteArrayOutputStream()));
            assertEquals(customer, view.selectBookingCustomer(List.of(customer)));
        }
        for (String query : List.of("0\n", "", "alex\n0\n", "alex\n")) {
            ConsoleView view = new ConsoleView(new ByteArrayInputStream(query.getBytes(StandardCharsets.UTF_8)),
                    new PrintStream(new ByteArrayOutputStream()));
            Customer other = new IndividualCustomer(UUID.randomUUID(), "Alex Jones", "other@example.test");
            assertEquals(null, view.selectBookingCustomer(List.of(customer, other)));
        }
    }

    @Test
    void savesBookingForChosenCustomerAfterAmbiguousNameAndInvalidChoices() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alex Smith", "first@example.test"));
        Customer chosen = customers.save(new IndividualCustomer(UUID.randomUUID(),
                "Alex Jones", "second@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), true);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\n  aLeX  \nnot a number\n-1\n3\n2\n"
                + "Alex\nalex.operator@example.test\n2026-12-02\n10:00\n11:00\n"
                + "12\n\nn\n" + "1\nWorkshop\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(chosen.id(), saved.getFirst().customerId());
        assertEquals(room.id(), saved.getFirst().classroomId());
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("Booking created successfully."));
        assertFalse(output.toString(StandardCharsets.UTF_8).contains("Customer ID:"));
        String confirmation = output.toString(StandardCharsets.UTF_8);
        assertTrue(confirmation.contains("Booking reference: " + saved.getFirst().id()));
        assertTrue(confirmation.contains("Customer: Alex Jones | second@example.test"));
        assertTrue(confirmation.contains("Classroom: Room A"));
        assertTrue(confirmation.contains("Start: 2026-12-02 10:00"));
        assertTrue(confirmation.contains("End: 2026-12-02 11:00"));
        assertTrue(confirmation.contains("Timezone: Europe/Stockholm"));
        assertTrue(confirmation.contains("Comments: Workshop"));
    }

    @Test
    void retriesBlankAndPartialEmailBeforeBookingWithExactEmail() {
        TestCustomers customers = new TestCustomers();
        Customer chosen = customers.save(new IndividualCustomer(UUID.randomUUID(),
                "Alice Smith", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\n   \nalice@\n  ALICE@EXAMPLE.TEST  \n"
                + "Alex\nalex.operator@example.test\n2026-12-02\n10:00\n11:00\n"
                + "12\n\nn\n" + "1\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(chosen.id(), saved.getFirst().customerId());
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Enter a customer name or email."));
        assertTrue(display.contains("No matching customers"));
        assertTrue(display.contains("Goodbye."));
    }

    @Test
    void cancellingOrEndingCustomerSelectionDoesNotStartBookingOrSave() {
        for (String selection : List.of("0\n0\n", "", "alex\n0\n0\n", "alex\n")) {
            TestCustomers customers = new TestCustomers();
            customers.save(new IndividualCustomer(UUID.randomUUID(), "Alex Smith", "first@example.test"));
            customers.save(new IndividualCustomer(UUID.randomUUID(), "Alex Jones", "second@example.test"));
            List<Booking> saved = new ArrayList<>();
            ByteArrayOutputStream output = new ByteArrayOutputStream();

            menu("11\n" + selection, output, customers, List.of(), List.of(), List.of(), saved).run();

            assertTrue(saved.isEmpty());
            String display = output.toString(StandardCharsets.UTF_8);
            assertFalse(display.contains("Booking user name"));
            assertFalse(display.contains("Booking created successfully."));
            assertTrue(display.contains("Goodbye."));
        }
    }

    @Test
    void bookingWithoutRegisteredCustomersReturnsToMenu() {
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        menu("11\n0\n", output, new TestCustomers(),
                List.of(), List.of(), List.of(), saved).run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Register a customer before creating a booking."));
        assertFalse(display.contains("Customer name or email"));
        assertTrue(saved.isEmpty());
    }

    @Test
    void booksRoomWithLowercaseOrMixedCaseEquipmentNames() {
        for (String equipmentInput : List.of("projector, whiteboard", "  pRoJeCtOr , WhItEbOaRd  ")) {
            Equipment projector = new Equipment(UUID.randomUUID(), "PROJECTOR");
            Equipment whiteboard = new Equipment(UUID.randomUUID(), "WHITEBOARD");
            Classroom room = new Classroom(UUID.randomUUID(), "Equipped Room", 20,
                    java.util.Set.of(projector, whiteboard), true);
            TestCustomers customers = new TestCustomers();
            Customer customer = customers.save(new IndividualCustomer(UUID.randomUUID(),
                    "Alice Smith", "alice@example.test"));
            List<Booking> saved = new ArrayList<>();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            String input = "11\nalice@example.test\nAlex\nalex.operator@example.test\n"
                    + "2026-12-02\n10:00\n11:00\n12\n" + equipmentInput
                    + "\ny\n" + "1\n\n0\n";

            menu(input, output, customers, List.of(room), List.of(),
                    List.of(projector, whiteboard), saved).run();

            assertEquals(1, saved.size(), equipmentInput);
            assertEquals(customer.id(), saved.getFirst().customerId());
            assertEquals(room.id(), saved.getFirst().classroomId());
            String display = output.toString(StandardCharsets.UTF_8);
            assertTrue(display.contains("Booking created successfully."));
            assertFalse(display.contains("Error:"), display);
        }
    }

    @Test
    void selectsNumberedClassroomAndRetriesInvalidChoicesWithoutShowingIds() {
        Classroom first = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        Classroom second = new Classroom(UUID.randomUUID(), "Room B", 30, java.util.Set.of(), true);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleView view = new ConsoleView(new ByteArrayInputStream(
                "invalid\n-1\n3\n2\n".getBytes(StandardCharsets.UTF_8)), new PrintStream(output));

        assertEquals(second, view.selectClassroom(List.of(first, second)));
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("1. Room A | capacity: 20"));
        assertTrue(display.contains("2. Room B | capacity: 30"));
        assertTrue(display.contains("Choose one of the listed classrooms."));
        assertFalse(display.contains(first.id().toString()));
        assertFalse(display.contains(second.id().toString()));
    }

    @Test
    void classroomSelectionSupportsCancellationEndOfInputAndEmptyResults() {
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        for (String input : List.of("0\n", "")) {
            ConsoleView view = new ConsoleView(new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                    new PrintStream(new ByteArrayOutputStream()));
            assertEquals(null, view.selectClassroom(List.of(room)));
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleView view = new ConsoleView(new ByteArrayInputStream(new byte[0]), new PrintStream(output));
        assertEquals(null, view.selectClassroom(List.of()));
        assertFalse(output.toString(StandardCharsets.UTF_8).contains("Select classroom"));
    }

    @Test
    void savesOnlyTheNumberedAvailableRoomAndCancelsWithoutSaving() {
        for (String selection : List.of("wrong\n3\n2\n\n0\n", "0\n0\n", "")) {
            Classroom small = new Classroom(UUID.randomUUID(), "Small", 2, java.util.Set.of(), false);
            Classroom first = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
            Classroom second = new Classroom(UUID.randomUUID(), "Room B", 30, java.util.Set.of(), false);
            TestCustomers customers = new TestCustomers();
            customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
            List<Booking> saved = new ArrayList<>();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            String input = "11\nalice@example.test\nAlex\nalex.operator@example.test\n"
                    + "2026-12-02\n10:00\n11:00\n12\n\nn\n" + selection;

            menu(input, output, customers, List.of(small, first, second), List.of(), List.of(), saved).run();

            if (selection.startsWith("wrong")) {
                assertEquals(1, saved.size());
                assertEquals(second.id(), saved.getFirst().classroomId());
            } else {
                assertTrue(saved.isEmpty());
                assertFalse(output.toString(StandardCharsets.UTF_8).contains("Optional comments"));
            }
            assertFalse(output.toString(StandardCharsets.UTF_8).contains("Classroom ID to book:"));
        }
    }

    @Test
    void failedBookingNeverShowsSuccessOrReference() {
        for (String details : List.of("\nalex.operator@example.test\n", "Alex\n\n")) {
            TestCustomers customers = new TestCustomers();
            customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
            Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
            List<Booking> saved = new ArrayList<>();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            String input = "11\nalice@example.test\n" + details
                    + "2026-12-02\n10:00\n11:00\n12\n\nn\n1\n\n0\n";
            menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();
            assertTrue(saved.isEmpty());
            assertFalse(output.toString(StandardCharsets.UTF_8).contains("Booking reference:"));
            assertFalse(output.toString(StandardCharsets.UTF_8).contains("Booking created successfully."));
        }
    }

    @Test
    void endOfInputBeforeCommentsDoesNotSaveOrConfirmBooking() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex.operator@example.test\n"
                + "2026-12-02\n10:00\n11:00\n12\n\nn\n1\n";
        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();
        assertTrue(saved.isEmpty());
        assertFalse(output.toString(StandardCharsets.UTF_8).contains("Booking reference:"));
        assertFalse(output.toString(StandardCharsets.UTF_8).contains("Booking created successfully."));
    }

    @Test
    void confirmationFormatsPersistedTimesAndOmitsEmptyComments() {
        Customer customer = new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test");
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        for (String comments : java.util.Arrays.asList(null, "", "  ")) {
            Booking saved = new Booking(UUID.randomUUID(), customer.id(), UUID.randomUUID(), room.id(),
                    OffsetDateTime.parse("2026-07-01T08:00Z"),
                    OffsetDateTime.parse("2026-07-01T09:00Z"), comments);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ConsoleView view = new ConsoleView(new ByteArrayInputStream(new byte[0]), new PrintStream(output));
            view.showBookingConfirmation(saved, customer, room);
            String display = output.toString(StandardCharsets.UTF_8);
            assertTrue(display.contains("Booking reference: " + saved.id()));
            assertTrue(display.contains("Start: 2026-07-01 10:00"));
            assertTrue(display.contains("End: 2026-07-01 11:00"));
            assertFalse(display.contains("Comments:"));
        }
    }

    @Test
    void cancelOrEndOfInputAtEveryBookingStepNeverSaves() {
        List<String> answers = List.of("alice@example.test", "Alex", "alex@example.test",
                "2026-12-02", "10:00", "11:00", "12", "", "n", "1");
        for (int step = 0; step <= answers.size(); step++) {
            for (String exit : List.of("CaNcEl\n0\n", "")) {
                TestCustomers customers = new TestCustomers();
                customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
                Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
                List<Booking> saved = new ArrayList<>();
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                String prefix = step == 0 ? "" : String.join("\n", answers.subList(0, step)) + "\n";

                menu("11\n" + prefix + exit, output, customers, List.of(room),
                        List.of(), List.of(), saved).run();

                assertTrue(saved.isEmpty(), "Step " + step);
                String display = output.toString(StandardCharsets.UTF_8);
                assertTrue(display.contains("Booking cancelled. No booking was saved."), "Step " + step);
                assertFalse(display.contains("Booking reference:"), "Step " + step);
                assertTrue(display.contains("Goodbye."));
            }
        }
    }

    @Test
    void backFromRoomPreservesAnswersAndRecalculatesAvailability() {
        Equipment projector = new Equipment(UUID.randomUUID(), "PROJECTOR");
        Classroom first = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(projector), false);
        Classroom second = new Classroom(UUID.randomUUID(), "Room B", 30, java.util.Set.of(projector), false);
        TestCustomers customers = new TestCustomers();
        Customer customer = customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n"
                + "2026-12-02\n10:00\n11:00\n12\nprojector\nn\n"
                + "BACK\nback\nback\n25\n\n\n1\nUpdated capacity\n0\n";

        menu(input, output, customers, List.of(first, second), List.of(), List.of(projector), saved).run();

        assertEquals(1, saved.size());
        assertEquals(customer.id(), saved.getFirst().customerId());
        assertEquals(second.id(), saved.getFirst().classroomId());
        assertEquals("Updated capacity", saved.getFirst().comments());
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("previous: projector"));
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("previous: n"));
    }

    @Test
    void backFromCommentsAllowsChangingRoomBeforeSaving() {
        Classroom first = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        Classroom second = new Classroom(UUID.randomUUID(), "Room B", 30, java.util.Set.of(), false);
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n"
                + "2026-12-02\n10:00\n11:00\n12\n\nn\n1\nback\n2\n\n0\n";

        menu(input, output, customers, List.of(first, second), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(second.id(), saved.getFirst().classroomId());
    }

    @Test
    void backFromBookingUserNameAllowsChoosingAnotherCustomer() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alex", "alex@example.test"));
        Customer alice = customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalex@example.test\nback\nalice@example.test\nAlex\nalex@example.test\n"
                + "2026-12-02\n10:00\n11:00\n12\n\nn\n1\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(alice.id(), saved.getFirst().customerId());
    }

    @Test
    void backFromAmbiguousCustomerResultsReturnsToSearch() {
        Customer alex = new IndividualCustomer(UUID.randomUUID(), "Alex Smith", "alex@example.test");
        Customer alice = new IndividualCustomer(UUID.randomUUID(), "Alice Smith", "alice@example.test");
        ConsoleView view = new ConsoleView(new ByteArrayInputStream(
                "smith\nback\nalice@example.test\n".getBytes(StandardCharsets.UTF_8)),
                new PrintStream(new ByteArrayOutputStream()));
        assertEquals(alice, view.selectBookingCustomer(List.of(alex, alice)));
    }

    @Test
    void noAvailabilityCanGoBackAndChangeRequirements() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n"
                + "2026-12-02\n10:00\n11:00\n12\n\ny\nback\nn\n1\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(room.id(), saved.getFirst().classroomId());
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("No available classrooms"));
    }

    @Test
    void backEditsTimesAndKeepsNameEmailAndOtherAnswers() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nback\n\nalex@example.test\n"
                + "2026-12-02\n10:00\nback\n\n11:00\n"
                + "back\nback\n12:00\n\n13:00\n12\n\nn\n1\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(BookingTimeFormat.parse("2026-12-02 12:00"), saved.getFirst().startsAt());
        assertEquals(BookingTimeFormat.parse("2026-12-02 13:00"), saved.getFirst().endsAt());
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("Booking end must be after its start on the same day."));
    }

    @Test
    void backCanClearPreviouslySelectedEquipment() {
        Equipment projector = new Equipment(UUID.randomUUID(), "PROJECTOR");
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n"
                + "2026-12-02\n10:00\n11:00\n12\nprojector\nback\n-\nn\n1\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(projector), saved).run();

        assertEquals(1, saved.size());
        assertEquals(room.id(), saved.getFirst().classroomId());
    }

    @Test
    void bookingEndTimeUsesStartDateAndRetriesInvalidTimes() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n2026-12-03\n9:00\n"
                + "2026-12-04 10:00\n9:00\n8:30\n24:00\n9:30\n12\n\nn\n1\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(BookingTimeFormat.parse("2026-12-03 9:00"), saved.getFirst().startsAt());
        assertEquals(BookingTimeFormat.parse("2026-12-03 9:30"), saved.getFirst().endsAt());
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("End time (same day 2026-12-03"));
        assertTrue(display.contains("Start: 2026-12-03 09:00"));
        assertTrue(display.contains("End: 2026-12-03 09:30"));
    }

    @Test
    void changingStartDateReusesEndClockTimeOnTheNewDate() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n2026-12-03\n9:00\n"
                + "9:30\nback\nback\nback\n2026-12-04\n9:00\n\n12\n\nn\n1\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(BookingTimeFormat.parse("2026-12-04 9:00"), saved.getFirst().startsAt());
        assertEquals(BookingTimeFormat.parse("2026-12-04 9:30"), saved.getFirst().endsAt());
    }

    @Test
    void explicitTodaySelectionUsesTodayAndRetainsItWhenRevisiting() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        var before = BookingTimeFormat.parseBookingDate("today");
        String input = "11\nalice@example.test\nAlex\nalex@example.test\ntoday\n"
                + "back\n\n9:00\n9:30\n12\n\nn\n1\n\n0\n";
        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();
        var after = BookingTimeFormat.parseBookingDate("today");
        assertEquals(1, saved.size());
        Booking booking = saved.getFirst();
        assertTrue(booking.startsAt().toLocalDate().equals(before) || booking.startsAt().toLocalDate().equals(after));
        assertEquals(booking.startsAt().plusMinutes(30), booking.endsAt());
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("previous: " + booking.startsAt().toLocalDate()));
    }

    @Test
    void dateSelectionDoesNotInferTodayFromATime() {
        TestCustomers customers = new TestCustomers();
        customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n9:00\n2027-01-05\n"
                + "9:00\n9:30\n12\n\nn\n1\n\n0\n";
        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();
        assertEquals(1, saved.size());
        assertEquals(BookingTimeFormat.parse("2027-01-05 9:00"), saved.getFirst().startsAt());
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("Enter today or a booking date as YYYY-MM-DD."));
    }

    @Test
    void showsSavedBookingConfirmationBeforeWaitingAndReturningToMenu() {
        TestCustomers customers = new TestCustomers();
        Customer customer = customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n2027-01-05\n"
                + "9:00\n9:30\n12\n\nn\n1\n\n\n2\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        String display = output.toString(StandardCharsets.UTF_8);
        int confirmation = display.indexOf("Booking confirmation");
        int reference = display.indexOf("Booking reference: " + saved.getFirst().id());
        int pause = display.indexOf("Press Enter to return to the menu:");
        int nextMenu = display.indexOf("Classroom Rental App", confirmation);
        assertTrue(confirmation >= 0);
        assertTrue(reference > confirmation);
        assertTrue(pause > reference);
        assertTrue(nextMenu > pause);
        assertTrue(display.substring(confirmation, pause).contains("Classroom: Room A"));
        assertTrue(display.substring(confirmation, pause).contains("End: 2027-01-05 09:30"));
        // The next menu action is still read after the acknowledgement.
        assertTrue(display.substring(nextMenu).contains(customer.id() + " | Alice | alice@example.test"));
        assertTrue(display.contains("Goodbye."));
    }

    @Test
    void updatesNumberedClassroomAfterInvalidSelection() {
        Classroom first = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        Classroom second = new Classroom(UUID.randomUUID(), "Room B", 30, java.util.Set.of(), false);
        List<Classroom> inventory = new ArrayList<>(List.of(first, second));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleView view = new ConsoleView(new ByteArrayInputStream(
                "5\n11\n2\nUpdated Room B\n40\n\ny\n0\n".getBytes(StandardCharsets.UTF_8)), new PrintStream(output));
        var controller = new ClassroomController(new ClassroomService(new InMemoryClassroomRepository(inventory), List::of));
        new ConsoleMenu(controller, new CustomerController(new CustomerService(new TestCustomers())),
                null, (BookingScheduleController) null, view).run();
        assertEquals(first, inventory.getFirst());
        assertEquals(new Classroom(second.id(), "Updated Room B", 40, java.util.Set.of(), true), inventory.get(1));
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Classroom updated."));
        assertTrue(display.contains("Choose one of the listed classrooms."));
        assertFalse(display.contains("Classroom ID:"));
    }

    @Test
    void cancellingNumberedClassroomUpdateLeavesInventoryUnchanged() {
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        for (String selection : List.of("0\n", "cancel\n", "back\n", "")) {
            List<Classroom> inventory = new ArrayList<>(List.of(room));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ConsoleView view = new ConsoleView(new ByteArrayInputStream(
                    ("5\n" + selection).getBytes(StandardCharsets.UTF_8)), new PrintStream(output));
            var controller = new ClassroomController(new ClassroomService(new InMemoryClassroomRepository(inventory), List::of));
            new ConsoleMenu(controller, new CustomerController(new CustomerService(new TestCustomers())),
                    null, (BookingScheduleController) null, view).run();
            assertEquals(List.of(room), inventory);
            assertFalse(output.toString(StandardCharsets.UTF_8).contains("Classroom name:"));
        }
    }

    @Test
    void unavailableRoomCanChangeTimesWithoutReenteringCustomerOrRequirements() {
        Equipment projector = new Equipment(UUID.randomUUID(), "PROJECTOR");
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(projector), true);
        TestCustomers customers = new TestCustomers();
        Customer customer = customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        Booking occupied = new Booking(UUID.randomUUID(), customer.id(), UUID.randomUUID(), room.id(),
                BookingTimeFormat.parse("2027-01-05 9:00"), BookingTimeFormat.parse("2027-01-05 10:00"), null);
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n2027-01-05\n9:00\n9:30\n"
                + "12\nprojector\ny\n1\n\n10:00\n10:30\n1\nWorkshop\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(occupied), List.of(projector), saved).run();

        assertEquals(1, saved.size());
        assertEquals(customer.id(), saved.getFirst().customerId());
        assertEquals(room.id(), saved.getFirst().classroomId());
        assertEquals(BookingTimeFormat.parse("2027-01-05 10:00"), saved.getFirst().startsAt());
        assertEquals(BookingTimeFormat.parse("2027-01-05 10:30"), saved.getFirst().endsAt());
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("1. Change date or time"));
        assertEquals(1, display.split("Required capacity", -1).length - 1);
        assertEquals(1, display.split("Customer name or email", -1).length - 1);
    }

    @Test
    void unavailableRoomCanChangeRequirementsAndKeepOriginalTimes() {
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
        TestCustomers customers = new TestCustomers();
        Customer customer = customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n2027-01-05\n9:00\n9:30\n"
                + "100\n\nn\nwrong\n9\n2\n12\n\n\n1\n\n\n0\n";

        menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

        assertEquals(1, saved.size());
        assertEquals(customer.id(), saved.getFirst().customerId());
        assertEquals(BookingTimeFormat.parse("2027-01-05 9:00"), saved.getFirst().startsAt());
        assertEquals(BookingTimeFormat.parse("2027-01-05 9:30"), saved.getFirst().endsAt());
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Choose 1 to change date/time"));
        assertEquals(1, display.split("Customer name or email", -1).length - 1);
        assertEquals(1, display.split("Start time", -1).length - 1);
    }

    @Test
    void unavailableRoomRecoveryCanRepeatAndCancelWithoutSaving() {
        for (String exit : List.of("0\n0\n", "cancel\n0\n", "")) {
            Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(), false);
            TestCustomers customers = new TestCustomers();
            customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
            List<Booking> saved = new ArrayList<>();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            String input = "11\nalice@example.test\nAlex\nalex@example.test\n2027-01-05\n9:00\n9:30\n"
                    + "100\n\nn\n1\n\n10:00\n10:30\n" + exit;

            menu(input, output, customers, List.of(room), List.of(), List.of(), saved).run();

            assertTrue(saved.isEmpty());
            String display = output.toString(StandardCharsets.UTF_8);
            assertEquals(2, display.split("No available classrooms", -1).length - 1);
            assertTrue(display.contains("Booking cancelled. No booking was saved."));
            assertFalse(display.contains("Booking reference:"));
        }
    }

    @Test
    void unregisteredEquipmentShowsSimpleMessageAndBookingCanContinue() {
        Equipment projector = new Equipment(UUID.randomUUID(), "PROJECTOR");
        Classroom room = new Classroom(UUID.randomUUID(), "Room A", 20, java.util.Set.of(projector), false);
        TestCustomers customers = new TestCustomers();
        Customer customer = customers.save(new IndividualCustomer(UUID.randomUUID(), "Alice", "alice@example.test"));
        List<Booking> saved = new ArrayList<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        String input = "11\nalice@example.test\nAlex\nalex@example.test\n2027-01-05\n9:00\n9:30\n"
                + "12\nmicrophone\nprojector\nn\n1\n\n\n0\n";
        menu(input, output, customers, List.of(room), List.of(), List.of(projector), saved).run();
        assertEquals(1, saved.size());
        assertEquals(customer.id(), saved.getFirst().customerId());
        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Error: Equipment not registered"));
        assertFalse(display.contains("Please choose from:"));
        assertTrue(display.contains("Booking created successfully."));
        assertFalse(display.contains("Unknown equipment"));
        assertEquals(1, display.split("Customer name or email", -1).length - 1);
    }

    @Test
    void displaysEmptyAndCommentedBookingSchedules() {
        ByteArrayOutputStream outputBytes = new ByteArrayOutputStream();
        try (PrintStream output = new PrintStream(outputBytes, true, StandardCharsets.UTF_8)) {
            ConsoleView view = new ConsoleView(new ByteArrayInputStream(new byte[0]), output);
            view.showBookings(List.of());
            view.showBookings(List.of(new Booking(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                    UUID.randomUUID(), OffsetDateTime.parse("2026-12-01T09:00Z"),
                    OffsetDateTime.parse("2026-12-01T10:00Z"), "Arrange projector")));
        }
        String display = outputBytes.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("No upcoming bookings found."));
        assertTrue(display.contains("Upcoming bookings (Europe/Stockholm)"));
        assertTrue(display.contains("Arrange projector"));
        assertTrue(display.contains("2026-12-01 10:00 to 2026-12-01 11:00"));
    }

    @Test
    void registersListsAndExitsFromTheConsoleMenu() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        TestCustomers repository = new TestCustomers();
        ConsoleMenu menu = menu("2\n1\n1\nAcme Ltd\nsales@acme.test\n"
                + "1\n2\nAlex Customer\nalex.customer@example.test\n2\n0\n", output, repository);

        menu.run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Classroom Rental App"));
        assertTrue(display.contains("No customers registered."));
        assertTrue(display.contains("Registered customer Acme Ltd."));
        assertTrue(display.contains("Registered customer Alex Customer."));
        assertTrue(display.contains("sales@acme.test"));
        assertTrue(display.contains("alex.customer@example.test"));
        assertTrue(display.contains("Goodbye."));
    }

    @Test
    void reportsInvalidMenuAndCustomerTypeChoices() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleMenu menu = menu("not a number\n1\n8\n0\n", output,
                new TestCustomers());

        menu.run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Choose one of the listed menu options."));
        assertTrue(display.contains("Choose company or individual."));
    }

    @Test
    void reportsValidationAndPersistenceFailures() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleMenu invalidInputMenu = menu("1\n1\n \ncompany@example.test\n0\n",
                output, new TestCustomers());
        invalidInputMenu.run();
        assertTrue(output.toString(StandardCharsets.UTF_8).contains("Company name must not be blank."));

        ByteArrayOutputStream persistenceOutput = new ByteArrayOutputStream();
        ConsoleMenu persistenceFailureMenu = menu("1\n2\nAlex Customer\nalex.customer@example.test\n0\n",
                persistenceOutput, new TestCustomers(true));
        persistenceFailureMenu.run();
        String persistenceMessage = persistenceOutput.toString(StandardCharsets.UTF_8);
        assertTrue(persistenceMessage.contains("Customer could not be saved. Please try again."));
        assertFalse(persistenceMessage.contains("secret_schema"));
    }

    @Test
    void searchesRoomsByRequirementsAndHidesRoomsWithOverlappingBookings() {
        Equipment projector = new Equipment(UUID.randomUUID(), "PROJECTOR");
        Classroom available = new Classroom(UUID.randomUUID(), "Available Room", 20,
                java.util.Set.of(projector), true);
        Classroom booked = new Classroom(UUID.randomUUID(), "Booked Room", 24,
                java.util.Set.of(projector), true);
        Booking existingBooking = new Booking(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                booked.id(), OffsetDateTime.parse("2026-12-02T09:00Z"),
                OffsetDateTime.parse("2026-12-02T10:00Z"), null);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleMenu menu = menu("7\n2026-12-02\n10:30\n11:30\n"
                        + "12\nPROJECTOR\ny\n0\n", output,
                new TestCustomers(), List.of(available, booked),
                List.of(existingBooking), List.of(projector));

        menu.run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Available Room | capacity: 20 | accessible: yes"));
        assertFalse(display.contains("Booked Room"));
    }

    @Test
    void reportsAmbiguousEquipmentAndKeepsTheMenuRunning() {
        Equipment projectorUppercase = new Equipment(UUID.randomUUID(), "PROJECTOR");
        Equipment projectorLowercase = new Equipment(UUID.randomUUID(), "projector");
        Classroom room = new Classroom(UUID.randomUUID(), "Projector Room", 20,
                java.util.Set.of(projectorUppercase), true);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleMenu menu = menu("7\n2026-12-02\n10:00\n11:00\n"
                        + "10\nPROJECTOR\ny\n0\n", output, new TestCustomers(),
                List.of(room), List.of(), List.of(projectorUppercase, projectorLowercase));

        menu.run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertTrue(display.contains("Equipment name is ambiguous: PROJECTOR"));
        assertTrue(display.contains("Goodbye."));
    }

    @Test
    void stopsSearchWhenTimeInputEndsBeforeCapacity() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ConsoleMenu menu = menu("7\n2026-12-02\n10:00\n", output,
                new TestCustomers());

        menu.run();

        String display = output.toString(StandardCharsets.UTF_8);
        assertFalse(display.contains("Required capacity:"));
        assertTrue(display.contains("Goodbye."));
    }

    private ConsoleMenu menu(String input, ByteArrayOutputStream output,
                              TestCustomers repository) {
        return menu(input, output, repository, List.of(), List.of(),
                List.of(new Equipment(UUID.randomUUID(), "PROJECTOR")));
    }

    private ConsoleMenu menu(String input, ByteArrayOutputStream output,
                             TestCustomers customerRepository,
                             List<Classroom> classrooms, List<Booking> bookings,
                             List<Equipment> equipment) {
        return menu(input, output, customerRepository, classrooms, bookings, equipment, new ArrayList<>());
    }

    private ConsoleMenu menu(String input, ByteArrayOutputStream output,
                             TestCustomers customerRepository,
                             List<Classroom> classrooms, List<Booking> bookings,
                             List<Equipment> equipment, List<Booking> savedBookings) {
        ConsoleView view = new ConsoleView(
                new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(output, true, StandardCharsets.UTF_8));
        ClassroomRepository classroomRepository = new InMemoryClassroomRepository(classrooms);
        BookingAvailabilityRepository bookingRepository = (startsAt, endsAt) -> bookings.stream()
                .filter(booking -> booking.overlaps(startsAt, endsAt))
                .toList();
        EquipmentRepository equipmentRepository = () -> equipment;
        RoomSearchService roomSearchService = new RoomSearchService(classroomRepository, bookingRepository);
        RoomSearchController roomSearchController = new RoomSearchController(roomSearchService,
                equipmentRepository);
        ClassroomController classroomController = new ClassroomController(
                new ClassroomService(classroomRepository, equipmentRepository));
        InMemoryBookingUserRepository bookingUsers = new InMemoryBookingUserRepository();
        BookingService bookingService = new BookingService(new InMemoryBookingRepository(bookingUsers, savedBookings),
                bookingUsers, classroomRepository, customerRepository,
                    Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        BookingController bookingController = new BookingController(bookingService,
                new RoomRequirementsFactory(equipmentRepository));
        return new ConsoleMenu(classroomController,
                new CustomerController(new CustomerService(customerRepository)), roomSearchController,
                bookingController, view);
    }

    private static final class TestCustomers implements CustomerRepository {
        private final List<Customer> customers = new ArrayList<>();
        private final boolean failOnSave;

        private TestCustomers() {
            this(false);
        }

        private TestCustomers(boolean failOnSave) {
            this.failOnSave = failOnSave;
        }

        @Override
        public Customer save(Customer customer) {
            if (failOnSave) {
                throw new PersistenceException("Customer could not be saved. Please try again.",
                        new IllegalStateException("secret_schema.customers_email_key"));
            }
            customers.add(customer);
            return customer;
        }

        @Override
        public Optional<Customer> findById(UUID customerId) {
            return customers.stream().filter(customer -> customer.id().equals(customerId)).findFirst();
        }

        @Override
        public List<Customer> findAll() {
            return List.copyOf(customers);
        }

        @Override
        public void update(Customer customer) {
            deleteById(customer.id());
            customers.add(customer);
        }

        @Override
        public void deleteById(UUID customerId) {
            customers.removeIf(customer -> customer.id().equals(customerId));
        }
    }

    private static final class InMemoryBookingRepository implements BookingRepository {
        private final List<Booking> bookings;
        private final InMemoryBookingUserRepository bookingUsers;

        private InMemoryBookingRepository(InMemoryBookingUserRepository bookingUsers, List<Booking> bookings) {
            this.bookingUsers = bookingUsers;
            this.bookings = bookings;
        }

        @Override
        public Booking save(Booking booking, BookingUser bookingUser) {
            if (!findOverlapping(booking.classroomId(), booking.startsAt(), booking.endsAt()).isEmpty()) {
                throw new IllegalArgumentException("The selected classroom is already booked for that time.");
            }
            BookingUser persistedUser = bookingUsers.findByEmail(bookingUser.email())
                    .orElseGet(() -> bookingUsers.save(bookingUser));
            Booking persisted = new Booking(booking.id(), booking.customerId(), persistedUser.id(),
                    booking.classroomId(), booking.startsAt(), booking.endsAt(), booking.comments());
            bookings.add(persisted);
            return persisted;
        }

        @Override
        public Optional<Booking> findById(UUID bookingId) {
            return bookings.stream().filter(booking -> booking.id().equals(bookingId)).findFirst();
        }

        @Override
        public List<Booking> findOverlapping(UUID classroomId, OffsetDateTime startsAt,
                                             OffsetDateTime endsAt) {
            return bookings.stream().filter(booking -> booking.classroomId().equals(classroomId)
                    && booking.overlaps(startsAt, endsAt)).toList();
        }

    }

    private static final class InMemoryBookingUserRepository implements BookingUserRepository {
        private final List<BookingUser> bookingUsers = new ArrayList<>();

        @Override
        public BookingUser save(BookingUser bookingUser) {
            bookingUsers.add(bookingUser);
            return bookingUser;
        }

        @Override
        public Optional<BookingUser> findById(UUID bookingUserId) {
            return bookingUsers.stream().filter(user -> user.id().equals(bookingUserId)).findFirst();
        }

        @Override
        public Optional<BookingUser> findByEmail(String email) {
            return bookingUsers.stream().filter(user -> user.email().equals(email)).findFirst();
        }
    }

    private record InMemoryClassroomRepository(List<Classroom> classrooms)
            implements ClassroomRepository {
        @Override
        public Classroom save(Classroom classroom) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Classroom> findById(UUID classroomId) {
            return classrooms.stream().filter(room -> room.id().equals(classroomId)).findFirst();
        }

        @Override
        public List<Classroom> findAll() {
            return classrooms;
        }

        @Override
        public void update(Classroom classroom) {
            for (int i = 0; i < classrooms.size(); i++) {
                if (classrooms.get(i).id().equals(classroom.id())) {
                    classrooms.set(i, classroom);
                    return;
                }
            }
            throw new ClassroomNotFoundException();
        }

        @Override
        public void deleteById(UUID classroomId) {
            throw new UnsupportedOperationException();
        }
    }
}
