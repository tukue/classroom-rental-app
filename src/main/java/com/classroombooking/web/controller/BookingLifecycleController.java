package com.classroombooking.web.controller;

import com.classroombooking.application.booking.BookingLifecycleService;
import com.classroombooking.domain.model.BookingRevision;
import com.classroombooking.web.dto.Responses.ScheduledBookingResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/bookings/{id}")
public class BookingLifecycleController {
    private final BookingLifecycleService bookings;

    public BookingLifecycleController(BookingLifecycleService bookings) { this.bookings = bookings; }

    public record CancelRequest(@NotNull @PositiveOrZero Long version) { }
    public record RescheduleRequest(@NotNull @PositiveOrZero Long version, @NotNull UUID classroomId,
                                    @NotNull OffsetDateTime startsAt, @NotNull OffsetDateTime endsAt) { }
    public record RevisionResponse(ScheduledBookingResponse booking, String status, long version, String event,
                                   String createdByUsername, String changedByUsername, OffsetDateTime changedAt) {
        static RevisionResponse from(BookingRevision revision) {
            return new RevisionResponse(ScheduledBookingResponse.from(revision.booking()), revision.status(),
                    revision.version(), revision.event(), revision.booking().createdByUsername(),
                    revision.changedByUsername(), revision.changedAt());
        }
    }

    @GetMapping
    public RevisionResponse get(@PathVariable UUID id) { return RevisionResponse.from(bookings.get(id)); }

    @GetMapping("/history")
    public List<RevisionResponse> history(@PathVariable UUID id) {
        return bookings.history(id).stream().map(RevisionResponse::from).toList();
    }

    @PostMapping("/cancel")
    public RevisionResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest request, Principal actor) {
        return RevisionResponse.from(bookings.cancel(id, request.version(), actor.getName()));
    }

    @PostMapping("/reschedule")
    public RevisionResponse reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleRequest request,
                                      Principal actor) {
        return RevisionResponse.from(bookings.reschedule(id, request.version(), request.classroomId(),
                request.startsAt(), request.endsAt(), actor.getName()));
    }
}
