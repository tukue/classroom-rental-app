package com.classroombooking.web.controller;

import com.classroombooking.application.booking.BookingScheduleService;
import com.classroombooking.domain.model.Booking;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoint for upcoming booking schedules. */
@RestController
@RequestMapping("/api/bookings")
public class BookingScheduleController {

    private final BookingScheduleService scheduleService;

    public BookingScheduleController(BookingScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @GetMapping("/upcoming")
    public List<Map<String, Object>> upcoming(
            @RequestParam(defaultValue = "all") String scope,
            @RequestParam(required = false) UUID id) {
        List<Booking> bookings = switch (scope) {
            case "all" -> scheduleService.allUpcoming();
            case "classroom" -> scheduleService.upcomingByClassroom(
                    requireId(id, "classroom id is required for scope=classroom"));
            case "customer" -> scheduleService.upcomingByCustomer(
                    requireId(id, "customer id is required for scope=customer"));
            default -> throw new IllegalArgumentException(
                    "scope must be one of: all, classroom, customer.");
        };
        return bookings.stream()
                .map(BookingScheduleController::toMap)
                .toList();
    }

    private static UUID requireId(UUID id, String message) {
        if (id == null) {
            throw new IllegalArgumentException(message);
        }
        return id;
    }

    private static Map<String, Object> toMap(Booking booking) {
        return Map.of(
                "id", booking.id(),
                "customerId", booking.customerId(),
                "bookingUserId", booking.bookingUserId(),
                "classroomId", booking.classroomId(),
                "startsAt", booking.startsAt().toString(),
                "endsAt", booking.endsAt().toString(),
                "comments", booking.comments() == null ? "" : booking.comments());
    }
}
