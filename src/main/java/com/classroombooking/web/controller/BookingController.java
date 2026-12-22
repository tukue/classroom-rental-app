package com.classroombooking.web.controller;

import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingRequest;
import com.classroombooking.domain.model.RoomRequirements;
import com.classroombooking.web.dto.Dtos.CreateBookingRequest;
import com.classroombooking.web.dto.Responses.CreatedBookingResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import java.security.Principal;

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

    /** Compatibility entry point for direct calls outside an authenticated web request. */
    public CreatedBookingResponse create(CreateBookingRequest request) {
        return create(request, null);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedBookingResponse create(@Valid @RequestBody CreateBookingRequest request, Principal principal) {
        // Direct Java calls do not run Bean Validation; preserve the same rejection here.
        if (request.minCapacity() < 0) {
            throw new IllegalArgumentException("minCapacity must not be negative.");
        }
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
        Booking booking = principal == null
                ? bookingService.createBooking(bookingRequest)
                : bookingService.createBooking(bookingRequest, principal.getName());
        return CreatedBookingResponse.from(booking);
    }

}
