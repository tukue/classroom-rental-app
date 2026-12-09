package com.classroombooking.domain.model;

import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BookingRequestTest {
    private static final UUID CUSTOMER = UUID.randomUUID();
    private static final UUID ROOM = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-12-03T09:00Z");
    private static final OffsetDateTime END = START.plusHours(1);
    private static final RoomRequirements REQUIREMENTS = new RoomRequirements(1, Set.of(), false);

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void rejectsMissingFieldsAndInvalidTimeRanges(UUID customer, UUID room, OffsetDateTime start,
                                                 OffsetDateTime end, RoomRequirements requirements,
                                                 String message) {
        var error = assertThrows(IllegalArgumentException.class,
                () -> new BookingRequest(customer, "Operator", "operator@example.test", room,
                        start, end, requirements, null));
        assertEquals(message, error.getMessage());
    }

    static Stream<Arguments> invalidRequests() {
        return Stream.of(
                Arguments.of(null, ROOM, START, END, REQUIREMENTS, "customerId is required."),
                Arguments.of(CUSTOMER, null, START, END, REQUIREMENTS, "classroomId is required."),
                Arguments.of(CUSTOMER, ROOM, null, END, REQUIREMENTS, "startsAt is required."),
                Arguments.of(CUSTOMER, ROOM, START, null, REQUIREMENTS, "endsAt is required."),
                Arguments.of(CUSTOMER, ROOM, START, END, null, "requirements is required."),
                Arguments.of(CUSTOMER, ROOM, START, START, REQUIREMENTS,
                        "Booking start must be before its end."),
                Arguments.of(CUSTOMER, ROOM, END, START, REQUIREMENTS,
                        "Booking start must be before its end."));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void rejectsBlankOperatorNameAndEmail(String value) {
        assertAll(
                () -> assertEquals("Booking user name must not be blank.",
                        assertThrows(IllegalArgumentException.class,
                                () -> request(value, "operator@example.test", null)).getMessage()),
                () -> assertEquals("Booking user email must not be blank.",
                        assertThrows(IllegalArgumentException.class,
                                () -> request("Operator", value, null)).getMessage()));
    }

    @Test
    void trimsOperatorDetailsAndComments() {
        var request = request(" Operator ", " operator@example.test ", " Workshop ");
        assertEquals("Operator", request.bookingUserName());
        assertEquals("operator@example.test", request.bookingUserEmail());
        assertEquals("Workshop", request.comments());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void treatsBlankCommentsAsAbsent(String comments) {
        assertNull(request("Operator", "operator@example.test", comments).comments());
    }

    private BookingRequest request(String name, String email, String comments) {
        return new BookingRequest(CUSTOMER, name, email, ROOM, START, END, REQUIREMENTS, comments);
    }
}
