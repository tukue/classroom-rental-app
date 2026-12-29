package com.classroombooking.web.controller;

import com.classroombooking.application.booking.BookingSeriesService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.domain.model.*;
import com.classroombooking.web.dto.Dtos.CreateBookingRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.security.Principal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/booking-series")
public class BookingSeriesController {
    private final BookingSeriesService series;
    private final RoomRequirementsFactory requirements;

    public BookingSeriesController(BookingSeriesService series, RoomRequirementsFactory requirements) {
        this.series = series;
        this.requirements = requirements;
    }

    public record CreateSeriesRequest(@NotNull @Valid CreateBookingRequest booking,
                                      @NotNull RecurrenceRule recurrence) { }
    public record CancelFutureRequest(@NotNull OffsetDateTime from) { }
    public record CancellationResponse(int cancelled) { }

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public BookingSeries create(@Valid @RequestBody CreateSeriesRequest request, Principal principal) {
        var b = request.booking();
        var needs = requirements.create(b.minCapacity() == 0 ? 1 : b.minCapacity(),
                b.equipment() == null ? null : String.join(",", b.equipment()), b.accessible());
        return series.create(new BookingRequest(b.customerId(), b.bookingUserName(), b.bookingUserEmail(),
                b.classroomId(), b.startsAt(), b.endsAt(), needs, b.comments()), request.recurrence(), principal.getName());
    }

    @GetMapping("/{id}")
    public BookingSeries get(@PathVariable UUID id) { return series.get(id); }

    @PostMapping("/{id}/cancel-future")
    public CancellationResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelFutureRequest request,
                                        Principal principal) {
        return new CancellationResponse(series.cancelFuture(id, request.from(), principal.getName()));
    }
}
