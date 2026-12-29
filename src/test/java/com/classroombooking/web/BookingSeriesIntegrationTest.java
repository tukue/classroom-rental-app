package com.classroombooking.web;

import com.classroombooking.application.booking.*;
import com.classroombooking.domain.model.*;
import com.classroombooking.domain.repository.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;

@EnabledIfSystemProperty(named = "db.integration", matches = "true")
@SpringBootTest(properties = "app.database.seed-demo=false")
class BookingSeriesIntegrationTest {
    @Autowired BookingSeriesService series;
    @Autowired BookingService bookings;
    @Autowired BookingLifecycleService lifecycle;
    @MockitoSpyBean BookingLifecycleRepository lifecycleRepository;
    @Autowired CustomerRepository customers;
    @Autowired ClassroomRepository classrooms;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.classroombooking.web.security.AccountStore accounts;
    String actor;
    @MockitoBean Clock bookingClock;
    final OffsetDateTime start = OffsetDateTime.parse("2027-01-01T10:00:00Z");
    final RecurrenceRule rule = new RecurrenceRule(RecurrenceRule.Frequency.DAILY, 3, "UTC");
    UUID customer;
    UUID room;
    String email;

    @BeforeEach void setup() {
        when(bookingClock.instant()).thenReturn(start.minusDays(1).toInstant());
        when(bookingClock.getZone()).thenReturn(ZoneOffset.UTC);
        customer = UUID.randomUUID(); room = UUID.randomUUID();
        email = UUID.randomUUID() + "@example.test";
        actor = "operator-" + email;
        accounts.create(actor, "isolated-series-password", "STAFF");
        customers.save(new IndividualCustomer(customer, "Series customer", email));
        classrooms.save(new Classroom(room, "Series " + room, 20, Set.of(), false));
    }

    BookingRequest request(int day) {
        return new BookingRequest(customer, "Series user", email, room, start.plusDays(day),
                start.plusDays(day).plusHours(1), new RoomRequirements(1, Set.of(), false), "series");
    }

    @AfterEach void cleanup() {
        jdbc.update("DELETE FROM booking_series_occurrences WHERE booking_id IN (SELECT booking_id FROM bookings WHERE classroom_id = ?)", room);
        jdbc.update("DELETE FROM booking_series WHERE NOT EXISTS (SELECT 1 FROM booking_series_occurrences o WHERE o.series_id = booking_series.series_id)");
        jdbc.update("DELETE FROM booking_history WHERE classroom_id = ?", room);
        jdbc.update("DELETE FROM bookings WHERE classroom_id = ?", room);
        jdbc.update("DELETE FROM classrooms WHERE classroom_id = ?", room);
        jdbc.update("DELETE FROM customers WHERE customer_id = ?", customer);
        jdbc.update("DELETE FROM booking_users WHERE email = ?", email);
        jdbc.update("DELETE FROM staff_accounts WHERE username = ?", actor);
    }

    @Test void membershipCancellationAndAudit() {
        var created = series.create(request(0), rule, actor);
        assertEquals(created, series.get(created.id()));
        lifecycle.cancel(created.bookingIds().get(1), 0, actor);
        assertEquals(1, series.cancelFuture(created.id(), start.plusDays(1), actor));
        assertEquals(0, series.cancelFuture(created.id(), start.plusDays(1), actor));
        assertEquals("ACTIVE", lifecycle.get(created.bookingIds().getFirst()).status());
        assertEquals(2, lifecycle.history(created.bookingIds().getLast()).size());
        assertThrows(BookingNotFoundException.class, () -> series.get(UUID.randomUUID()));
    }

    @Test void lateConflictRollsBackBookingsUserHistoryAndSeries() {
        // Pre-existing reservation uses a different identity so the new user's insert must roll back.
        BookingRequest existing = request(2);
        bookings.createBooking(new BookingRequest(customer, "Existing", "existing-" + email, room,
                existing.startsAt(), existing.endsAt(), existing.requirements(), ""));
        int seriesBefore = jdbc.queryForObject("SELECT count(*) FROM booking_series", Integer.class);
        try {
            assertThrows(BookingDuplicateException.class, () -> series.create(request(0), rule, actor));
            assertEquals(seriesBefore, jdbc.queryForObject("SELECT count(*) FROM booking_series", Integer.class));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM bookings WHERE classroom_id = ?", Integer.class, room));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM booking_history WHERE classroom_id = ?", Integer.class, room));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM booking_users WHERE email = ?", Integer.class, email));
        } finally {
            jdbc.update("DELETE FROM booking_history WHERE classroom_id = ?", room);
            jdbc.update("DELETE FROM bookings WHERE classroom_id = ?", room);
            jdbc.update("DELETE FROM booking_users WHERE email = ?", "existing-" + email);
        }
    }

    @Test void concurrentSeriesHaveOneWinnerAndNoPartialBookings() throws Exception {
        var go = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> create = () -> {
                go.await();
                try { series.create(request(0), rule, actor); return true; }
                catch (BookingDuplicateException expected) { return false; }
            };
            var first = pool.submit(create); var second = pool.submit(create); go.countDown();
            assertNotEquals(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
            assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM bookings WHERE classroom_id = ?", Integer.class, room));
        }
    }
    @Test void concurrentOccurrenceEditRollsBackWholeFutureCancellation() throws Exception {
        var created = series.create(request(0), rule, actor);
        UUID firstId = created.bookingIds().getFirst();
        UUID secondId = created.bookingIds().get(1);
        var snapshotRead = new CountDownLatch(1);
        var editCommitted = new CountDownLatch(1);
        doAnswer(call -> {
            var snapshot = call.callRealMethod();
            snapshotRead.countDown();
            if (!editCommitted.await(20, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out waiting for edit");
            return snapshot;
        }).when(lifecycleRepository).get(secondId);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var cancellation = pool.submit(() -> series.cancelFuture(created.id(), start, actor));
            try {
                assertTrue(snapshotRead.await(20, TimeUnit.SECONDS));
                lifecycle.cancel(secondId, 0, actor);
            } finally { editCommitted.countDown(); }
            var failure = assertThrows(ExecutionException.class, () -> cancellation.get(20, TimeUnit.SECONDS));
            assertInstanceOf(com.classroombooking.application.persistence.ConcurrentUpdateException.class, failure.getCause());
        }
        assertEquals("ACTIVE", lifecycle.get(firstId).status());
        assertEquals(1, lifecycle.history(firstId).size());
        assertEquals("CANCELLED", lifecycle.get(secondId).status());
    }

}
