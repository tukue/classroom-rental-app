package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.application.booking.BookingDuplicateException;
import com.classroombooking.application.booking.BookingNotFoundException;
import com.classroombooking.application.booking.BookingStateConflictException;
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
        // Read the current version before the history query, so a concurrent commit
        // can only add newer snapshots rather than cause a false missing-history error.
        BookingEntity current = entityManager.find(BookingEntity.class, id);
        List<BookingRevision> result = entityManager.createQuery(
                "select h from BookingHistoryEntity h where h.id = :id order by h.version", BookingHistoryEntity.class)
                .setParameter("id", id).getResultList().stream().map(BookingHistoryEntity::revision).toList();
        if (current != null && result.stream().noneMatch(revision -> revision.version() == current.version)) {
            throw missingSnapshot(id, current.version);
        }
        if (result.isEmpty()) throw new BookingNotFoundException();
        return result;
    }

    @Override
    @Transactional
    public BookingRevision cancel(UUID id, long version, String actor) {
        BookingEntity booking = editable(id, version);
        booking.cancel(actor);
        return flush(booking);
    }

    // Declare expected validation exceptions so Spring preserves them instead of translating
    // IllegalArgumentException subclasses into data-access failures.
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
        if (!"ACTIVE".equals(booking.status)) throw new BookingStateConflictException();
        // Do not advance a booking with a missing current audit snapshot.
        snapshot(id, version);
        return booking;
    }

    private BookingRevision flush(BookingEntity booking) {
        try {
            entityManager.flush();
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
        return snapshot(booking.id, booking.version);
    }

    private BookingRevision snapshot(UUID id, long version) {
        BookingHistoryEntity history = entityManager.find(BookingHistoryEntity.class, new BookingHistoryEntity.Key(id, version));
        if (history == null) throw missingSnapshot(id, version);
        return history.revision();
    }

    private static PersistenceException missingSnapshot(UUID id, long version) {
        return new PersistenceException("Booking history snapshot missing for id=" + id + " version=" + version + ".", null);
    }
}
