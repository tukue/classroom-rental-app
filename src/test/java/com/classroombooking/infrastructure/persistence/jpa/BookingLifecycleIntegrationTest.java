package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.booking.*;
import com.classroombooking.application.classroom.ClassroomNotFoundException;
import com.classroombooking.application.persistence.ConcurrentUpdateException;
import com.classroombooking.domain.model.*;
import com.classroombooking.domain.repository.*;
import com.classroombooking.infrastructure.database.ConnectionFactory;
import com.classroombooking.infrastructure.persistence.JdbcBookingRepository;
import com.classroombooking.infrastructure.persistence.JdbcBookingAvailabilityRepository;
import jakarta.persistence.EntityManagerFactory;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "db.integration", matches = "true")
@SpringBootTest(classes = com.classroombooking.web.ClassroomBookingWebApplication.class,
        properties = "app.database.seed-demo=false")
class BookingLifecycleIntegrationTest {
    @Autowired BookingLifecycleRepository lifecycle;
    @Autowired BookingRepository bookings;
    @Autowired CustomerRepository customers;
    @Autowired ClassroomRepository classrooms;
    @Autowired BookingScheduleRepository schedules;
    @Autowired BookingAvailabilityRepository availability;
    @Autowired ConnectionFactory connections;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired EntityManagerFactory entityManagers;
    private final UUID customerId = UUID.randomUUID();
    private final UUID roomId = UUID.randomUUID();
    private final UUID secondRoomId = UUID.randomUUID();
    private final UUID contactId = UUID.randomUUID();
    private final String actor = "lifecycle-" + UUID.randomUUID() + "@example.test";
    private static final OffsetDateTime START = OffsetDateTime.parse("2027-01-04T09:00:00Z");
    private Booking original;

    @BeforeEach void fixtures() {
        jdbc.update("INSERT INTO staff_accounts(username, password_hash, role) VALUES (?, 'unused', 'STAFF')", actor);
        customers.save(new IndividualCustomer(customerId, "Lifecycle", actor));
        classrooms.save(new Classroom(roomId, "Lifecycle " + roomId, 10, Set.of(), false));
        classrooms.save(new Classroom(secondRoomId, "Lifecycle " + secondRoomId, 10, Set.of(), false));
        original = save(roomId, START, START.plusHours(1));
    }

    private Booking save(UUID room, OffsetDateTime start, OffsetDateTime end) {
        return bookings.save(new Booking(UUID.randomUUID(), customerId, contactId, room, start, end,
                "Keep this comment", actor), new BookingUser(contactId, "Contact", actor));
    }

    @AfterEach void cleanup() {
        jdbc.update("DELETE FROM bookings WHERE customer_id = ?", customerId);
        jdbc.update("DELETE FROM booking_history WHERE customer_id = ?", customerId);
        jdbc.update("DELETE FROM booking_users WHERE email = ?", actor);
        jdbc.update("DELETE FROM customers WHERE customer_id = ?", customerId);
        jdbc.update("DELETE FROM classrooms WHERE classroom_id IN (?, ?)", roomId, secondRoomId);
        jdbc.update("DELETE FROM staff_accounts WHERE username = ?", actor);
    }

    @Test void cancellationRetainsBookingAndHistoryAndReleasesRoomForBothAdapters() {
        var result = lifecycle.cancel(original.id(), 0, actor);
        assertEquals("CANCELLED", result.status());
        assertEquals(1, result.version());
        assertEquals(original, bookings.findById(original.id()).orElseThrow());
        assertEquals(List.of("CREATED", "CANCELLED"), lifecycle.history(original.id()).stream().map(BookingRevision::event).toList());
        assertEquals(actor, result.changedByUsername());
        assertNotNull(result.changedAt());
        assertTrue(bookings.findOverlapping(roomId, START, START.plusHours(1)).isEmpty());
        assertTrue(availability.findOverlapping(START, START.plusHours(1)).stream().noneMatch(b -> b.id().equals(original.id())));
        assertTrue(schedules.findUpcomingByClassroom(roomId, START).isEmpty());
        var console = new JdbcBookingRepository(connections);
        assertTrue(console.findOverlapping(roomId, START, START.plusHours(1)).isEmpty());
        assertTrue(console.findUpcomingByClassroom(roomId, START).isEmpty());
        assertTrue(new JdbcBookingAvailabilityRepository(connections).findOverlapping(START, START.plusHours(1))
                .stream().noneMatch(b -> b.id().equals(original.id())));
        assertNotNull(save(roomId, START, START.plusHours(1)));
        assertThrows(BookingStateConflictException.class, () -> lifecycle.cancel(original.id(), 1, actor));
        assertThrows(BookingStateConflictException.class, () -> lifecycle.reschedule(original.id(), 1, secondRoomId, START, START.plusHours(1), actor));
    }

    @Test void reschedulePreservesIdentityOriginalDetailsAndEverySuccessfulRevision() {
        var moved = lifecycle.reschedule(original.id(), 0, secondRoomId, START.plusHours(2), START.plusHours(3), actor);
        assertEquals(original.id(), moved.booking().id());
        assertEquals(original.customerId(), moved.booking().customerId());
        assertEquals(original.bookingUserId(), moved.booking().bookingUserId());
        assertEquals(original.comments(), moved.booking().comments());
        assertEquals(actor, moved.booking().createdByUsername());
        assertEquals(secondRoomId, moved.booking().classroomId());
        assertEquals(original, lifecycle.history(original.id()).getFirst().booking());
        assertEquals("RESCHEDULED", moved.event());
        assertTrue(bookings.findOverlapping(roomId, START, START.plusHours(1)).isEmpty());
        assertEquals(1, bookings.findOverlapping(secondRoomId, START.plusHours(2), START.plusHours(3)).size());
        // Self-overlap and adjacent bookings are legal; only other active reservations block the move.
        var shifted = lifecycle.reschedule(original.id(), 1, secondRoomId, START.plusMinutes(150), START.plusHours(3), actor);
        assertEquals(2, shifted.version());
        assertNotNull(save(secondRoomId, START.plusHours(3), START.plusHours(4)));
        assertEquals(3, lifecycle.history(original.id()).size());
    }

    @Test void overlapAndInvalidTargetsLeaveBookingAndHistoryUntouched() {
        save(secondRoomId, START, START.plusHours(1));
        assertThrows(BookingDuplicateException.class, () -> lifecycle.reschedule(original.id(), 0, secondRoomId, START, START.plusHours(1), actor));
        assertThrows(ClassroomNotFoundException.class, () -> lifecycle.reschedule(original.id(), 0, UUID.randomUUID(), START, START.plusHours(1), actor));
        assertThrows(IllegalArgumentException.class, () -> lifecycle.reschedule(original.id(), 0, roomId, START, START.plusHours(1), actor));
        assertThrows(ConcurrentUpdateException.class, () -> lifecycle.cancel(original.id(), 9, actor));
        assertThrows(BookingNotFoundException.class, () -> lifecycle.get(UUID.randomUUID()));
        assertThrows(BookingNotFoundException.class, () -> lifecycle.history(UUID.randomUUID()));
        assertEquals(original, lifecycle.get(original.id()).booking());
        assertEquals(1, lifecycle.history(original.id()).size());
    }

    @Test void missingCurrentSnapshotFailsSafelyAndDoesNotAdvanceTheBooking() {
        var moved = lifecycle.reschedule(original.id(), 0, secondRoomId, START.plusHours(2), START.plusHours(3), actor);
        // Corrupt only this disposable test booking; keep the earlier snapshot.
        assertEquals(1, jdbc.update("DELETE FROM booking_history WHERE booking_id = ? AND version = ?", original.id(), 1L));
        var error = assertThrows(com.classroombooking.application.persistence.PersistenceException.class,
                () -> lifecycle.get(original.id()));
        assertTrue(error.getMessage().contains("version=1"));
        assertThrows(com.classroombooking.application.persistence.PersistenceException.class,
                () -> lifecycle.history(original.id()));
        assertThrows(com.classroombooking.application.persistence.PersistenceException.class,
                () -> lifecycle.cancel(original.id(), 1, actor));
        assertThrows(com.classroombooking.application.persistence.PersistenceException.class,
                () -> lifecycle.reschedule(original.id(), 1, roomId, START, START.plusHours(1), actor));
        assertEquals(moved.booking(), bookings.findById(original.id()).orElseThrow());
        assertEquals(1L, jdbc.queryForObject("SELECT version FROM bookings WHERE booking_id = ?",
                Long.class, original.id()));
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM bookings WHERE booking_id = ?",
                String.class, original.id()));
        assertEquals(1L, jdbc.queryForObject("SELECT count(*) FROM booking_history WHERE booking_id = ?",
                Long.class, original.id()));
    }

    @Test void transactionRollbackRestoresBookingAndDiscardsHistorySnapshot() {
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            lifecycle.reschedule(original.id(), 0, secondRoomId, START, START.plusHours(1), actor);
            assertEquals(2, lifecycle.history(original.id()).size());
            tx.setRollbackOnly();
        });
        assertEquals(original, lifecycle.get(original.id()).booking());
        assertEquals(0, lifecycle.get(original.id()).version());
        assertEquals(1, lifecycle.history(original.id()).size());
        assertEquals(1, bookings.findOverlapping(roomId, START, START.plusHours(1)).size());
    }

    @Test void invalidOperatorRollsBackBothBookingAndHistory() {
        assertThrows(com.classroombooking.application.persistence.PersistenceException.class,
                () -> lifecycle.cancel(original.id(), 0, "missing-operator@example.test"));
        assertEquals(original, lifecycle.get(original.id()).booking());
        assertEquals("ACTIVE", lifecycle.get(original.id()).status());
        assertEquals(1, lifecycle.history(original.id()).size());
    }

    @Test void databaseConstraintStillRejectsAnOverlappingMoveAndRollsBackAudit() {
        save(secondRoomId, START, START.plusHours(1));
        var manager = entityManagers.createEntityManager();
        try {
            manager.getTransaction().begin();
            var entity = manager.find(BookingEntity.class, original.id());
            entity.reschedule(secondRoomId, START, START.plusHours(1), actor);
            assertThrows(RuntimeException.class, manager::flush);
        } finally {
            if (manager.getTransaction().isActive()) manager.getTransaction().rollback();
            manager.close();
        }
        assertEquals(original, lifecycle.get(original.id()).booking());
        assertEquals(1, lifecycle.history(original.id()).size());
    }

    @Test void concurrentCancellationAndRescheduleCannotOverwriteOneAnother() throws Exception {
        var ready = new CountDownLatch(2);
        var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Boolean> cancel = pool.submit(() -> race(ready, go, () -> lifecycle.cancel(original.id(), 0, actor)));
            Future<Boolean> move = pool.submit(() -> race(ready, go, () -> lifecycle.reschedule(original.id(), 0, secondRoomId, START, START.plusHours(1), actor)));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            assertNotEquals(cancel.get(15, TimeUnit.SECONDS), move.get(15, TimeUnit.SECONDS));
        }
        assertEquals(1, lifecycle.get(original.id()).version());
        assertEquals(2, lifecycle.history(original.id()).size());
    }

    private boolean race(CountDownLatch ready, CountDownLatch go, Runnable write) throws Exception {
        ready.countDown();
        assertTrue(go.await(10, TimeUnit.SECONDS));
        try { write.run(); return true; }
        catch (ConcurrentUpdateException expected) { return false; }
    }
}
