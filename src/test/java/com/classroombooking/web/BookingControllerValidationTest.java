package com.classroombooking.web;

import com.classroombooking.application.booking.BookingService;
import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingRequest;
import com.classroombooking.domain.model.RoomRequirements;
import com.classroombooking.web.controller.BookingController;
import com.classroombooking.web.dto.Dtos.CreateBookingRequest;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Exercises direct calls that bypass Spring MVC's Bean Validation. */
class BookingControllerValidationTest {
    @ParameterizedTest
    @ValueSource(ints = {-1, Integer.MIN_VALUE})
    void rejectsNegativeCapacityBeforeCallingDependencies(int capacity) {
        BookingService bookings = mock(BookingService.class);
        RoomRequirementsFactory requirements = mock(RoomRequirementsFactory.class);
        BookingController controller = new BookingController(bookings, requirements);

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> controller.create(request(capacity)));

        assertEquals("minCapacity must not be negative.", error.getMessage());
        verifyNoInteractions(bookings, requirements);
    }

    @ParameterizedTest
    @CsvSource({"0, 1", "1, 1", "25, 25"})
    void defaultsOnlyZeroAndPreservesPositiveCapacity(int capacity, int expected) {
        BookingService bookings = mock(BookingService.class);
        RoomRequirementsFactory requirements = mock(RoomRequirementsFactory.class);
        when(requirements.create(expected, null, false))
                .thenReturn(new RoomRequirements(expected, Set.of(), false));
        when(bookings.createBooking(any())).thenAnswer(invocation -> {
            BookingRequest request = invocation.getArgument(0);
            return new Booking(UUID.randomUUID(), request.customerId(), UUID.randomUUID(),
                    request.classroomId(), request.startsAt(), request.endsAt(), request.comments());
        });

        new BookingController(bookings, requirements).create(request(capacity));

        ArgumentCaptor<BookingRequest> saved = ArgumentCaptor.forClass(BookingRequest.class);
        verify(bookings).createBooking(saved.capture());
        assertEquals(expected, saved.getValue().requirements().requiredCapacity());
    }

    private CreateBookingRequest request(int capacity) {
        return new CreateBookingRequest(UUID.randomUUID(), UUID.randomUUID(), "Alice",
                "alice@example.test", OffsetDateTime.parse("2027-03-10T09:00:00Z"),
                OffsetDateTime.parse("2027-03-10T10:00:00Z"), capacity, false, null, null);
    }
}
