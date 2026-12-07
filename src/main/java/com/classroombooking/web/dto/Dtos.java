package com.classroombooking.web.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Request/response payloads shared by the web controllers. */
public final class Dtos {

    private Dtos() {
    }

    public record RegisterCustomerRequest(String type, String name, String email) {
    }

    public record ClassroomRequest(String name, int seatingCapacity,
                                   List<String> equipment, boolean accessible) {
    }

    public record SearchRequest(int minCapacity, boolean accessible,
                                List<String> equipment,
                                OffsetDateTime startsAt, OffsetDateTime endsAt) {
    }

    public record CreateBookingRequest(UUID customerId, UUID classroomId,
                                       String bookingUserName, String bookingUserEmail,
                                       OffsetDateTime startsAt, OffsetDateTime endsAt,
                                       int minCapacity, boolean accessible,
                                       List<String> equipment, String comments) {
    }

    public record ErrorResponse(String error) {
    }
}
