package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.booking.BookingDuplicateException;
import com.classroombooking.application.booking.BookingNotFoundException;
import com.classroombooking.application.classroom.ClassroomNotFoundException;
import com.classroombooking.application.persistence.ConcurrentUpdateException;
import com.classroombooking.application.persistence.PersistenceException;
import com.classroombooking.domain.model.BookingRevision;
import com.classroombooking.domain.repository.BookingLifecycleRepository;
import jakarta.persistence.*;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JpaBookingLifecycleRepository implements BookingLifecycleRepository {
    @PersistenceContext private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public BookingRevision get(UUID id) {
        BookingEntity booking = required(id);
        return snapshot(id, booking.version);
    }

    @Override
    @Transactional(readOnly = true)
    public List<BookingRevision> history(UUID id) {
        List<BookingRevision> result = entityManager.createQuery(
                "select h from BookingHistoryEntity h where h.id = :id order by h.version", BookingHistoryEntity.class)
                .setParameter("id", id).getResultList().stream().map(BookingHistoryEntity::revision).toList();
        if (result.isEmpty()) throw new BookingNotFoundException();
        return result;
    }

    // Declare expected validation exceptions so Spring preserves them instead of translating
    // IllegalArgumentException subclasses into data-access failures.
    @Override
    @Transactional
    public BookingRevision cancel(UUID id, long version, String actor) throws BookingDuplicateException {
        BookingEntity booking = editable(id, version);
        booking.cancel(actor);
        return flush(booking);
    }

    @Override
    @Transactional
    public BookingRevision reschedule(UUID id, long version, UUID room, OffsetDateTime start,
                                      OffsetDateTime end, String actor) throws IllegalArgumentException {
        BookingEntity booking = editable(id, version);
        // Same lock as creation: hold the destination room until snapshot and booking commit together.
        if (entityManager.find(ClassroomEntity.class, room, LockModeType.PESSIMISTIC_WRITE) == null) {
            throw new ClassroomNotFoundException();
        }
        if (booking.classroomId.equals(room) && booking.startsAt.isEqual(start) && booking.endsAt.isEqual(end)) {
            throw new IllegalArgumentException("Select a different classroom or time.");
        }
        Long overlaps = entityManager.createQuery("select count(b) from BookingEntity b "
                        + "where b.status = 'ACTIVE' and b.classroomId = :room and b.id <> :id "
                        + "and b.startsAt < :end and b.endsAt > :start", Long.class)
                .setParameter("room", room).setParameter("id", id)
                .setParameter("start", start).setParameter("end", end).getSingleResult();
        if (overlaps > 0) throw new BookingDuplicateException("The selected classroom is already booked for that time.");
        booking.reschedule(room, start, end, actor);
        return flush(booking);
    }

    private BookingEntity required(UUID id) {
        BookingEntity booking = entityManager.find(BookingEntity.class, id);
        if (booking == null) throw new BookingNotFoundException();
        return booking;
    }

    private BookingEntity editable(UUID id, long version) {
        BookingEntity booking = required(id);
        if (booking.version != version) throw new ConcurrentUpdateException();
        if (!"ACTIVE".equals(booking.status)) throw new BookingDuplicateException("Cancelled bookings cannot be changed.");
        return booking;
    }

    private BookingRevision flush(BookingEntity booking) {
        try {
            entityManager.flush();
            return snapshot(booking.id, booking.version);
        } catch (RuntimeException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof OptimisticLockException
                        || cause instanceof org.springframework.dao.OptimisticLockingFailureException) {
                    throw new ConcurrentUpdateException(failure);
                }
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                        && "23P01".equals(violation.getSQLState())) {
                    throw new BookingDuplicateException("The selected classroom is already booked for that time.", failure);
                }
            }
            throw new PersistenceException("Unable to change the booking.", failure);
        }
    }

    private BookingRevision snapshot(UUID id, long version) {
        return entityManager.find(BookingHistoryEntity.class, new BookingHistoryEntity.Key(id, version)).revision();
    }
}
