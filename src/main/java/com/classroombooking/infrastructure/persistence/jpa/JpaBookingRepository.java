package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.booking.BookingDuplicateException;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingUser;
import com.classroombooking.domain.repository.BookingRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaBookingRepository implements BookingRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional
    public Booking save(Booking booking, BookingUser bookingUser) {
        try {
            // Serialize booking writes per classroom. The exclusion constraint remains a final
            // database-level guard, while this lock makes the overlap check race-free.
            ClassroomEntity room = entityManager.find(ClassroomEntity.class, booking.classroomId(),
                    LockModeType.PESSIMISTIC_WRITE);
            if (room == null) throw new IllegalArgumentException("Select an existing classroom.");
            if (!findOverlapping(booking.classroomId(), booking.startsAt(), booking.endsAt()).isEmpty()) {
                throw new BookingDuplicateException("The selected classroom is already booked for that time.");
            }
            BookingUserEntity user = entityManager.createQuery(
                            "select u from BookingUserEntity u where u.email = :email", BookingUserEntity.class)
                    .setParameter("email", bookingUser.email()).getResultStream().findFirst().orElse(null);
            if (user == null) {
                user = new BookingUserEntity(bookingUser.id(), bookingUser.name(), bookingUser.email());
                entityManager.persist(user);
            }
            BookingEntity entity = new BookingEntity();
            entity.id = booking.id();
            entity.customerId = booking.customerId();
            entity.bookingUserId = user.id;
            entity.classroomId = booking.classroomId();
            entity.startsAt = booking.startsAt();
            entity.endsAt = booking.endsAt();
            entity.comments = booking.comments();
            entity.createdByUsername = booking.createdByUsername();
            entityManager.persist(entity);
            entityManager.flush();
            return JpaMappings.booking(entity);
        } catch (RuntimeException exception) {
            if (exception instanceof BookingDuplicateException duplicate) throw duplicate;
            if (hasSqlState(exception, "23P01")) {
                throw new BookingDuplicateException("The selected classroom is already booked for that time.", exception);
            }
            throw new PersistenceException("Booking could not be saved. Please try again.", exception);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Booking> findById(UUID bookingId) {
        return Optional.ofNullable(entityManager.find(BookingEntity.class, bookingId)).map(JpaMappings::booking);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Booking> findOverlapping(UUID classroomId, OffsetDateTime startsAt, OffsetDateTime endsAt) {
        return entityManager.createQuery("select b from BookingEntity b where b.classroomId = :classroomId "
                        + "and b.startsAt < :endsAt and b.endsAt > :startsAt order by b.startsAt", BookingEntity.class)
                .setParameter("classroomId", classroomId).setParameter("startsAt", startsAt)
                .setParameter("endsAt", endsAt).getResultList().stream().map(JpaMappings::booking).toList();
    }

    private static boolean hasSqlState(Throwable exception, String sqlState) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation && violation.getSQLException() != null
                    && sqlState.equals(violation.getSQLException().getSQLState())) return true;
        }
        return false;
    }
}
