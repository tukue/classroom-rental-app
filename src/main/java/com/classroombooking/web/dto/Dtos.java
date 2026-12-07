package com.classroombooking.web.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Request/response payloads shared by the web controllers. */
public final class Dtos {

    private Dtos() {
    }

    public record RegisterCustomerRequest(
            @NotBlank(message = "type must be COMPANY or INDIVIDUAL.")
            @Pattern(regexp = "(?i)COMPANY|INDIVIDUAL",
                    message = "type must be COMPANY or INDIVIDUAL.") String type,
            @NotBlank(message = "Customer name must not be blank.") String name,
            @NotBlank(message = "Email must not be blank.")
            @Email(message = "Email must be valid.") String email) {
    }

    public record ClassroomRequest(
            @NotBlank(message = "Classroom name must not be blank.") String name,
            @Positive(message = "seatingCapacity must be positive.") int seatingCapacity,
            List<@NotBlank(message = "Equipment names must not be blank.") String> equipment,
            boolean accessible) {
    }

    public record CreateBookingRequest(
            @NotNull(message = "customerId is required.") UUID customerId,
            @NotNull(message = "classroomId is required.") UUID classroomId,
            @NotBlank(message = "Booking user name must not be blank.") String bookingUserName,
            @NotBlank(message = "Booking user email must not be blank.")
            @Email(message = "Booking user email must be valid.") String bookingUserEmail,
            @NotNull(message = "startsAt is required.") OffsetDateTime startsAt,
            @NotNull(message = "endsAt is required.") OffsetDateTime endsAt,
            @PositiveOrZero(message = "minCapacity must not be negative.") int minCapacity,
            boolean accessible,
            List<@NotBlank(message = "Equipment names must not be blank.") String> equipment,
            String comments) {
    }

    public record ErrorResponse(String error) {
    }
}
