package com.classroombooking.application.booking;

import com.classroombooking.domain.model.BookingRevision;
import com.classroombooking.domain.repository.BookingLifecycleRepository;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Validates lifecycle requests before delegating the complete atomic write. */
public class BookingLifecycleService {
    private final BookingLifecycleRepository bookings;
    private final Clock clock;

    public BookingLifecycleService(BookingLifecycleRepository bookings, Clock clock) {
        this.bookings = Objects.requireNonNull(bookings);
        this.clock = Objects.requireNonNull(clock);
    }

    public BookingRevision get(UUID id) { return bookings.get(Objects.requireNonNull(id)); }
    public List<BookingRevision> history(UUID id) { return bookings.history(Objects.requireNonNull(id)); }

    public BookingRevision cancel(UUID id, long version, String actor) {
        validate(id, version, actor);
        return bookings.cancel(id, version, actor);
    }

    public BookingRevision reschedule(UUID id, long version, UUID room,
                                      OffsetDateTime start, OffsetDateTime end, String actor) {
        validate(id, version, actor);
        if (room == null || start == null || end == null || !start.isBefore(end)
                || start.toInstant().isBefore(clock.instant())) {
            throw new IllegalArgumentException("Select a classroom and a future time with start before end.");
        }
        return bookings.reschedule(id, version, room, start, end, actor);
    }

    private static void validate(UUID id, long version, String actor) {
        if (id == null || version < 0 || actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("Booking, non-negative version and operator are required.");
        }
    }
}
