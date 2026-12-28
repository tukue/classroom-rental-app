package com.classroombooking.infrastructure.persistence;

import com.classroombooking.application.booking.BookingDuplicateException;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.repository.BookingRepository;
import com.classroombooking.domain.repository.BookingScheduleRepository;
import com.classroombooking.infrastructure.database.ConnectionFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** JDBC booking persistence with transactional conflict checks. */
public final class JdbcBookingRepository implements BookingRepository, BookingScheduleRepository {
    private static final Logger LOGGER = Logger.getLogger(JdbcBookingRepository.class.getName());
    private static final String BOOKING_COLUMNS = "booking_id, customer_id, booking_user_id, "
            + "classroom_id, starts_at, ends_at, comments, created_by_username";

    private final ConnectionFactory connectionFactory;

    public JdbcBookingRepository(ConnectionFactory connectionFactory) {
        this.connectionFactory = Objects.requireNonNull(connectionFactory);
    }

    /** Rechecks room availability and inserts in one transaction; PostgreSQL protects concurrent inserts. */
    @Override
    public Booking save(Booking booking, BookingUser bookingUser) {
        String sql = "INSERT INTO bookings (booking_id, customer_id, booking_user_id, classroom_id, "
                + "starts_at, ends_at, comments, created_by_username) VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection connection = connectionFactory.openConnection()) {
            connection.setAutoCommit(false);
            try {
                if (hasOverlap(connection, booking.classroomId(), booking.startsAt(), booking.endsAt())) {
                    throw new BookingDuplicateException(
                            "The selected classroom is already booked for that time.");
                }
                UUID persistedBookingUserId = findOrCreateBookingUser(connection, bookingUser);
                Booking persistedBooking = new Booking(booking.id(), booking.customerId(),
                        persistedBookingUserId, booking.classroomId(), booking.startsAt(),
                        booking.endsAt(), booking.comments(), booking.createdByUsername());
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.setObject(1, persistedBooking.id());
                    statement.setObject(2, persistedBooking.customerId());
                    statement.setObject(3, persistedBooking.bookingUserId());
                    statement.setObject(4, persistedBooking.classroomId());
                    statement.setObject(5, persistedBooking.startsAt());
                    statement.setObject(6, persistedBooking.endsAt());
                    statement.setString(7, persistedBooking.comments());
                    statement.setString(8, persistedBooking.createdByUsername());
                    statement.executeUpdate();
                }
                connection.commit();
                return persistedBooking;
            } catch (SQLException exception) {
                rollback(connection, exception);
                if ("23P01".equals(exception.getSQLState())) {
                    throw new BookingDuplicateException(
                            "The selected classroom is already booked for that time.", exception);
                }
                LOGGER.log(Level.WARNING, "Could not save classroom booking.", exception);
                throw new PersistenceException("Booking could not be saved. Please try again.", exception);
            } catch (RuntimeException exception) {
                rollback(connection, exception);
                throw exception;
            }
        } catch (SQLException exception) {
            LOGGER.log(Level.WARNING, "Could not open a transaction to save the booking.", exception);
            throw new PersistenceException("Booking could not be saved. Please try again.", exception);
        }
    }

    @Override
    public Optional<Booking> findById(UUID bookingId) {
        return query("SELECT " + BOOKING_COLUMNS + " FROM bookings WHERE booking_id = ?",
                statement -> statement.setObject(1, bookingId)).stream().findFirst();
    }

    @Override
    public List<Booking> findOverlapping(UUID classroomId, OffsetDateTime startsAt,
                                         OffsetDateTime endsAt) {
        String sql = "SELECT " + BOOKING_COLUMNS + " FROM bookings "
                + "WHERE status = 'ACTIVE' AND classroom_id = ? AND starts_at < ? AND ends_at > ? ORDER BY starts_at";
        return query(sql, statement -> {
            statement.setObject(1, classroomId);
            statement.setObject(2, endsAt);
            statement.setObject(3, startsAt);
        });
    }

    @Override
    public List<Booking> findAllUpcoming(OffsetDateTime from) {
        return findUpcoming("", null, from);
    }

    @Override
    public List<Booking> findUpcomingByClassroom(UUID classroomId, OffsetDateTime from) {
        return findUpcoming(" AND classroom_id = ?", Objects.requireNonNull(classroomId), from);
    }

    @Override
    public List<Booking> findUpcomingByCustomer(UUID customerId, OffsetDateTime from) {
        return findUpcoming(" AND customer_id = ?", Objects.requireNonNull(customerId), from);
    }

    private List<Booking> findUpcoming(String scope, UUID id, OffsetDateTime from) {
        Objects.requireNonNull(from, "from");
        // Scope fragments are fixed internally; caller-provided values are bound parameters.
        return query("SELECT " + BOOKING_COLUMNS + " FROM bookings WHERE status = 'ACTIVE' AND starts_at >= ?" + scope,
                statement -> {
                    statement.setObject(1, from);
                    if (id != null) {
                        statement.setObject(2, id);
                    }
                });
    }

    private boolean hasOverlap(Connection connection, UUID classroomId,
                               OffsetDateTime startsAt, OffsetDateTime endsAt) throws SQLException {
        String sql = "SELECT 1 FROM bookings WHERE status = 'ACTIVE' AND classroom_id = ? "
                + "AND starts_at < ? AND ends_at > ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, classroomId);
            statement.setObject(2, endsAt);
            statement.setObject(3, startsAt);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    private UUID findOrCreateBookingUser(Connection connection, BookingUser bookingUser)
            throws SQLException {
        String insertSql = "INSERT INTO booking_users (booking_user_id, name, email) VALUES (?, ?, ?) "
                + "ON CONFLICT (email) DO NOTHING";
        try (PreparedStatement statement = connection.prepareStatement(insertSql)) {
            statement.setObject(1, bookingUser.id());
            statement.setString(2, bookingUser.name());
            statement.setString(3, bookingUser.email());
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT booking_user_id FROM booking_users WHERE email = ?")) {
            statement.setString(1, bookingUser.email());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    throw new SQLException("Booking user was not available after insert.");
                }
                return resultSet.getObject("booking_user_id", UUID.class);
            }
        }
    }

    private List<Booking> query(String sql, StatementBinder binder) {
        List<Booking> bookings = new ArrayList<>();
        try (Connection connection = connectionFactory.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            binder.bind(statement);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    bookings.add(mapBooking(resultSet));
                }
            }
            return List.copyOf(bookings);
        } catch (SQLException exception) {
            LOGGER.log(Level.WARNING, "Could not retrieve booking data.", exception);
            throw new PersistenceException("Booking data could not be retrieved. Please try again.", exception);
        }
    }

    private Booking mapBooking(ResultSet resultSet) throws SQLException {
        return new Booking(
                resultSet.getObject("booking_id", UUID.class),
                resultSet.getObject("customer_id", UUID.class),
                resultSet.getObject("booking_user_id", UUID.class),
                resultSet.getObject("classroom_id", UUID.class),
                resultSet.getObject("starts_at", OffsetDateTime.class),
                resultSet.getObject("ends_at", OffsetDateTime.class),
                resultSet.getString("comments"), resultSet.getString("created_by_username"));
    }

    private void rollback(Connection connection, Exception original) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            original.addSuppressed(rollbackFailure);
        }
    }

    @FunctionalInterface
    private interface StatementBinder {
        void bind(PreparedStatement statement) throws SQLException;
    }
}
