package com.classroombooking.application.booking;

import com.classroombooking.domain.model.*;
import com.classroombooking.domain.repository.*;
import java.time.*;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;

/** The transaction encloses all booking writes, identity creation, history and series links. */
public class BookingSeriesService {
    private final BookingService bookings;
    private final BookingSeriesRepository series;
    private final BookingLifecycleRepository lifecycle;
    private final Clock clock;

    public BookingSeriesService(BookingService bookings, BookingSeriesRepository series,
                                BookingLifecycleRepository lifecycle, Clock clock) {
        this.bookings = bookings;
        this.series = series;
        this.lifecycle = lifecycle;
        this.clock = clock;
    }

    @Transactional
    public BookingSeries create(BookingRequest request, RecurrenceRule rule, String actor) {
        validateActor(actor);
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(rule, "recurrence");
        var occurrences = rule.expand(request.startsAt(), request.endsAt());
        List<UUID> ids = new ArrayList<>();
        for (var occurrence : occurrences) {
            BookingRequest next = new BookingRequest(request.customerId(), request.bookingUserName(),
                    request.bookingUserEmail(), request.classroomId(), occurrence.startsAt(), occurrence.endsAt(),
                    request.requirements(), request.comments());
            ids.add(bookings.createBooking(next, actor).id());
        }
        BookingSeries created = new BookingSeries(UUID.randomUUID(), rule, ids);
        series.save(created);
        return created;
    }

    @Transactional(readOnly = true)
    public BookingSeries get(UUID id) { return series.get(Objects.requireNonNull(id)); }

    @Transactional
    public int cancelFuture(UUID id, OffsetDateTime from, String actor) {
        validateActor(actor);
        if (from == null || from.toInstant().isBefore(clock.instant())) {
            throw new IllegalArgumentException("from must be now or in the future.");
        }
        int cancelled = 0;
        for (UUID bookingId : series.get(Objects.requireNonNull(id)).bookingIds()) {
            var current = lifecycle.get(bookingId);
            if ("ACTIVE".equals(current.status()) && !current.booking().startsAt().isBefore(from)) {
                lifecycle.cancel(bookingId, current.version(), actor);
                cancelled++;
            }
        }
        return cancelled;
    }

    private static void validateActor(String actor) {
        if (actor == null || actor.isBlank()) throw new IllegalArgumentException("Operator is required.");
    }
}
