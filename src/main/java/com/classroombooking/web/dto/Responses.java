package com.classroombooking.web.dto;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.CompanyCustomer;
import com.classroombooking.domain.model.Customer;
import com.classroombooking.domain.model.Equipment;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Stable JSON response contracts; persistence and domain objects stay behind the web boundary. */
public final class Responses {
    private Responses() {
    }

    public record CustomerResponse(UUID id, String type, String name, String email, long customerNumber) {
        public static CustomerResponse from(Customer customer) {
            return new CustomerResponse(customer.id(),
                    customer instanceof CompanyCustomer ? "COMPANY" : "INDIVIDUAL",
                    customer.name(), customer.email(), customer.customerNumber());
        }
    }

    public record EquipmentResponse(UUID id, String name) {
        public static EquipmentResponse from(Equipment equipment) {
            return new EquipmentResponse(equipment.id(), equipment.name());
        }
    }

    public record ClassroomResponse(UUID id, String name, int seatingCapacity,
                                    boolean accessible, List<EquipmentResponse> equipment) {
        public static ClassroomResponse from(Classroom classroom) {
            return new ClassroomResponse(classroom.id(), classroom.name(), classroom.seatingCapacity(),
                    classroom.accessible(), classroom.equipment().stream()
                            .sorted(Comparator.comparing(Equipment::name))
                            .map(EquipmentResponse::from).toList());
        }
    }

    public record AvailableRoomResponse(UUID id, String name, int seatingCapacity,
                                        boolean accessible, List<String> equipment) {
        public static AvailableRoomResponse from(Classroom classroom) {
            return new AvailableRoomResponse(classroom.id(), classroom.name(), classroom.seatingCapacity(),
                    classroom.accessible(), classroom.equipment().stream().map(Equipment::name).sorted().toList());
        }
    }

    public record CreatedBookingResponse(UUID id, UUID customerId, UUID classroomId,
                                         String startsAt, String endsAt, String comments) {
        public static CreatedBookingResponse from(Booking booking) {
            return new CreatedBookingResponse(booking.id(), booking.customerId(), booking.classroomId(),
                    booking.startsAt().toString(), booking.endsAt().toString(), commentsOrEmpty(booking));
        }
    }

    public record ScheduledBookingResponse(UUID id, UUID customerId, UUID bookingUserId, UUID classroomId,
                                           String startsAt, String endsAt, String comments) {
        public static ScheduledBookingResponse from(Booking booking) {
            return new ScheduledBookingResponse(booking.id(), booking.customerId(), booking.bookingUserId(),
                    booking.classroomId(), booking.startsAt().toString(), booking.endsAt().toString(),
                    commentsOrEmpty(booking));
        }
    }

    private static String commentsOrEmpty(Booking booking) {
        return booking.comments() == null ? "" : booking.comments();
    }
}
