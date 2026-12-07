package com.classroombooking.web.controller;

import com.classroombooking.application.classroom.ClassroomService;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.web.dto.Dtos.ClassroomRequest;
import java.util.List;
import com.classroombooking.web.dto.Responses.ClassroomResponse;
import com.classroombooking.web.dto.Responses.EquipmentResponse;
import java.util.UUID;
import jakarta.validation.Valid;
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
    public List<ClassroomResponse> listClassrooms() {
        return classroomService.listClassrooms().stream()
                .map(ClassroomResponse::from)
                .toList();
    }

    @PostMapping("/classrooms")
    @ResponseStatus(HttpStatus.CREATED)
    public ClassroomResponse create(@Valid @RequestBody ClassroomRequest request) {
        Classroom classroom = classroomService.create(
                request.name(), request.seatingCapacity(),
                request.equipment() == null ? List.of() : request.equipment(),
                request.accessible());
        return ClassroomResponse.from(classroom);
    }

    @PutMapping("/classrooms/{id}")
    public ClassroomResponse update(@PathVariable UUID id, @Valid @RequestBody ClassroomRequest request) {
        return ClassroomResponse.from(classroomService.update(id, request.name(), request.seatingCapacity(),
                request.equipment() == null ? List.of() : request.equipment(), request.accessible()));
    }

    @DeleteMapping("/classrooms/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        classroomService.delete(id);
    }

    @GetMapping("/equipment")
    public List<EquipmentResponse> listEquipment() {
        return classroomService.listEquipment().stream().map(EquipmentResponse::from).toList();
    }
}
