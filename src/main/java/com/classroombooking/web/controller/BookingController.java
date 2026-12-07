package com.classroombooking.web.controller;

import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingRequest;
import com.classroombooking.domain.model.RoomRequirements;
import com.classroombooking.web.dto.Dtos.CreateBookingRequest;
import java.util.Map;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoint for creating bookings. */
@RestController
@RequestMapping("/api/bookings")
public class BookingController {

    private final BookingService bookingService;
    private final RoomRequirementsFactory requirementsFactory;

    public BookingController(BookingService bookingService,
                             RoomRequirementsFactory requirementsFactory) {
        this.bookingService = bookingService;
        this.requirementsFactory = requirementsFactory;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@Valid @RequestBody CreateBookingRequest request) {
        RoomRequirements requirements = requirementsFactory.create(
                request.minCapacity() == 0 ? 1 : request.minCapacity(),
                request.equipment() == null ? null : String.join(",", request.equipment()),
                request.accessible());
        BookingRequest bookingRequest = new BookingRequest(
                request.customerId(),
                request.bookingUserName(),
                request.bookingUserEmail(),
                request.classroomId(),
                request.startsAt(),
                request.endsAt(),
                requirements,
                request.comments());
        Booking booking = bookingService.createBooking(bookingRequest);
        return toMap(booking);
    }

    private static Map<String, Object> toMap(Booking booking) {
        return Map.of(
                "id", booking.id(),
                "customerId", booking.customerId(),
                "classroomId", booking.classroomId(),
                "startsAt", booking.startsAt().toString(),
                "endsAt", booking.endsAt().toString(),
                "comments", booking.comments() == null ? "" : booking.comments());
    }
}
