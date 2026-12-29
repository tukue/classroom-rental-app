package com.classroombooking.infrastructure.database;

import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.*;
import com.classroombooking.infrastructure.persistence.*;
import java.sql.Connection;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

/** Attribution writes and upgrades use isolated schemas in the disposable test database. */
@EnabledIfSystemProperty(named = "db.integration", matches = "true")
class BookingAttributionIntegrationTest {
    private final ConnectionFactory database = DatabaseManager.getInstance();
    private String schema;
    private ConnectionFactory connections;
    private Customer customer;
    private Classroom room;
    private final BookingUser contact = new BookingUser(UUID.randomUUID(), "Booking Contact", "contact@example.test");
    private static final OffsetDateTime START = OffsetDateTime.parse("2027-01-04T09:00:00Z");

    @BeforeEach
    void database() throws Exception {
        schema = "test_booking_actor_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection connection = database.openConnection(); Statement sql = connection.createStatement()) {
            sql.execute("CREATE SCHEMA " + schema);
        }
        connections = () -> {
            Connection connection = database.openConnection();
            connection.setSchema(schema);
            return connection;
        };
        new DatabaseInitializer(connections).initialize(false);
        customer = new JdbcCustomerRepository(connections)
                .save(new IndividualCustomer(UUID.randomUUID(), "Customer", "customer@example.test"));
        room = new JdbcClassroomRepository(connections)
                .save(new Classroom(UUID.randomUUID(), "Room", 10, Set.of(), false));
        try (Connection connection = connections.openConnection(); Statement sql = connection.createStatement()) {
            sql.execute("INSERT INTO staff_accounts(username, password_hash, role) VALUES ('staff@example.test', 'unused-test-hash', 'STAFF')");
        }
    }

    @AfterEach
    void cleanup() throws Exception {
        if (schema != null) {
            try (Connection connection = database.openConnection(); Statement sql = connection.createStatement()) {
                sql.execute("DROP SCHEMA " + schema + " CASCADE");
            }
        }
    }

    private Booking booking(String actor) {
        return new Booking(UUID.randomUUID(), customer.id(), contact.id(), room.id(), START,
                START.plusHours(1), "Preserve this comment", actor);
    }

    @Test
    void actorSurvivesPersistenceAndStaysSeparateFromContact() {
        Booking saved = new JdbcBookingRepository(connections).save(booking("staff@example.test"), contact);
        var restartedRepository = new JdbcBookingRepository(connections);
        assertEquals(saved, restartedRepository.findById(saved.id()).orElseThrow());
        assertEquals("staff@example.test", saved.createdByUsername());
        assertEquals("contact@example.test", new JdbcBookingUserRepository(connections)
                .findById(saved.bookingUserId()).orElseThrow().email());
        assertEquals("staff@example.test", restartedRepository.findAllUpcoming(START).getFirst().createdByUsername());
    }

    @Test
    void invalidAccountReferenceRollsBackBookingAndContactTogether() {
        var repository = new JdbcBookingRepository(connections);
        Booking invalid = booking("missing@example.test");
        assertThrows(PersistenceException.class, () -> repository.save(invalid, contact));
        assertTrue(repository.findById(invalid.id()).isEmpty());
        assertTrue(new JdbcBookingUserRepository(connections).findByEmail(contact.email()).isEmpty());
        assertTrue(repository.findOverlapping(room.id(), START, START.plusHours(1)).isEmpty());
        assertEquals("staff@example.test", repository.save(booking("staff@example.test"), contact).createdByUsername());
    }

    @Test
    void localConsoleBookingsRemainUnattributed() {
        Booking saved = new JdbcBookingRepository(connections).save(booking(null), contact);
        assertNull(new JdbcBookingRepository(connections).findById(saved.id()).orElseThrow().createdByUsername());
    }

    @Test
    void upgradeFromV3PreservesHistoricalBookingAndContactWithoutInventingCreator() throws Exception {
        Booking historical = booking(null);
        try (Connection connection = connections.openConnection(); Statement sql = connection.createStatement()) {
            sql.execute("DROP TABLE booking_series_occurrences");
                sql.execute("DROP TABLE booking_series");
                sql.execute("DELETE FROM schema_migrations WHERE version = 7");
                sql.execute("DROP TRIGGER bookings_history ON bookings");
                sql.execute("DROP FUNCTION record_booking_history()");
                sql.execute("DROP TABLE booking_history");
                sql.execute("ALTER TABLE bookings DROP CONSTRAINT bookings_active_no_overlap");
                sql.execute("ALTER TABLE bookings ADD CONSTRAINT bookings_classroom_id_tstzrange_excl EXCLUDE USING gist (classroom_id WITH =, tstzrange(starts_at, ends_at, '[)') WITH &&)");
                sql.execute("ALTER TABLE bookings DROP COLUMN status, DROP COLUMN version, DROP COLUMN changed_by_username");
                sql.execute("DELETE FROM schema_migrations WHERE version = 6");
                sql.execute("ALTER TABLE bookings DROP COLUMN created_by_username");
            sql.execute("DELETE FROM schema_migrations WHERE version = 5");
            sql.execute("ALTER TABLE classrooms DROP COLUMN version");
            sql.execute("ALTER TABLE customers DROP COLUMN version");
            sql.execute("ALTER TABLE staff_accounts DROP COLUMN version");
            sql.execute("DELETE FROM schema_migrations WHERE version = 4");
        }
        new JdbcBookingUserRepository(connections).save(contact);
        try (Connection connection = connections.openConnection(); var sql = connection.prepareStatement(
                "INSERT INTO bookings(booking_id, customer_id, booking_user_id, classroom_id, starts_at, ends_at, comments) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            sql.setObject(1, historical.id());
            sql.setObject(2, historical.customerId());
            sql.setObject(3, historical.bookingUserId());
            sql.setObject(4, historical.classroomId());
            sql.setObject(5, historical.startsAt());
            sql.setObject(6, historical.endsAt());
            sql.setString(7, historical.comments());
            sql.executeUpdate();
        }
        new SchemaMigrationRunner(connections).migrate();
        new SchemaMigrationRunner(connections).migrate();
        assertEquals(historical, new JdbcBookingRepository(connections).findById(historical.id()).orElseThrow());
        try (Connection connection = connections.openConnection(); Statement sql = connection.createStatement();
             var rows = sql.executeQuery("SELECT event, changed_by_username, changed_at, comments FROM booking_history")) {
            assertTrue(rows.next());
            assertEquals("BASELINE", rows.getString("event"));
            assertNull(rows.getString("changed_by_username"));
            assertNotNull(rows.getObject("changed_at"));
            assertEquals(historical.comments(), rows.getString("comments"));
            assertFalse(rows.next());
        }

        assertEquals(customer.customerNumber(), new JdbcCustomerRepository(connections)
                .findById(customer.id()).orElseThrow().customerNumber());
        assertEquals(contact, new JdbcBookingUserRepository(connections).findById(contact.id()).orElseThrow());
        try (Connection connection = connections.openConnection(); Statement sql = connection.createStatement();
             var rows = sql.executeQuery("SELECT count(*) FROM schema_migrations WHERE version = 4")) {
            assertTrue(rows.next());
            assertEquals(1, rows.getInt(1));
        }
    }
}
