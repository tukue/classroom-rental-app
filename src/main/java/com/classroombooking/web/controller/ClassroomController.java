package com.classroombooking.web.controller;

import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.web.dto.Dtos.ClassroomRequest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for classroom CRUD and equipment catalog. */
@RestController
@RequestMapping("/api")
public class ClassroomController {

    private final ClassroomService classroomService;

    public ClassroomController(ClassroomService classroomService) {
        this.classroomService = classroomService;
    }

    @GetMapping("/classrooms")
    public List<Map<String, Object>> listClassrooms() {
        return classroomService.listClassrooms().stream()
                .map(ClassroomController::toMap)
                .toList();
    }

    @PostMapping("/classrooms")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody ClassroomRequest request) {
        Classroom classroom = classroomService.create(
                request.name(), request.seatingCapacity(),
                request.equipment() == null ? List.of() : request.equipment(),
                request.accessible());
        return toMap(classroom);
    }

    @PutMapping("/classrooms/{id}")
    public Map<String, Object> update(@PathVariable UUID id, @RequestBody ClassroomRequest request) {
        classroomService.update(id, request.name(), request.seatingCapacity(),
                request.equipment() == null ? List.of() : request.equipment(),
                request.accessible());
        return toMap(classroomService.listClassrooms().stream()
                .filter(classroom -> classroom.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Classroom not found.")));
    }

    @DeleteMapping("/classrooms/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        classroomService.delete(id);
    }

    @GetMapping("/equipment")
    public List<Map<String, Object>> listEquipment() {
        return classroomService.listEquipment().stream()
                .map(equipment -> Map.<String, Object>of(
                        "id", equipment.id(),
                        "name", equipment.name()))
                .toList();
    }

    private static Map<String, Object> toMap(Classroom classroom) {
        List<Map<String, Object>> equipment = classroom.equipment().stream()
                .map(item -> Map.<String, Object>of("id", item.id(), "name", item.name()))
                .toList();
        return Map.of(
                "id", classroom.id(),
                "name", classroom.name(),
                "seatingCapacity", classroom.seatingCapacity(),
                "accessible", classroom.accessible(),
                "equipment", equipment);
    }
}
