package com.classroombooking.web.controller;

import com.classroombooking.application.roomsearch.RoomRequirementsFactory;
import com.classroombooking.application.roomsearch.RoomSearchService;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.RoomRequirements;
import com.classroombooking.web.dto.Dtos.SearchRequest;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoint for available-room search. */
@RestController
@RequestMapping("/api/rooms")
public class RoomSearchController {

    private final RoomSearchService roomSearchService;
    private final RoomRequirementsFactory requirementsFactory;

    public RoomSearchController(RoomSearchService roomSearchService,
                                RoomRequirementsFactory requirementsFactory) {
        this.roomSearchService = roomSearchService;
        this.requirementsFactory = requirementsFactory;
    }

    @GetMapping("/search")
    public List<Map<String, Object>> search(
            @RequestParam int minCapacity,
            @RequestParam(defaultValue = "false") boolean accessible,
            @RequestParam(required = false) String equipment,
            @RequestParam String startsAt,
            @RequestParam String endsAt) {

        RoomRequirements requirements = requirementsFactory.create(
                minCapacity, equipment, accessible);
        List<Classroom> rooms = roomSearchService.findAvailableRooms(
                requirements,
                java.time.OffsetDateTime.parse(startsAt),
                java.time.OffsetDateTime.parse(endsAt));
        return rooms.stream().map(room -> Map.<String, Object>of(
                "id", room.id(),
                "name", room.name(),
                "seatingCapacity", room.seatingCapacity(),
                "accessible", room.accessible(),
                "equipment", room.equipment().stream()
                        .map(item -> item.name())
                        .sorted()
                        .toList()))
                .toList();
    }
}
