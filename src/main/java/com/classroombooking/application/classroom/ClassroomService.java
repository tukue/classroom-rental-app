package com.classroombooking.application.classroom;

import com.classroombooking.application.equipment.EquipmentNotRegisteredException;
import com.classroombooking.domain.model.Classroom;
import com.classroombooking.domain.model.Equipment;
import com.classroombooking.domain.repository.ClassroomRepository;
import com.classroombooking.domain.repository.EquipmentRepository;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class ClassroomService {
    private final ClassroomRepository classrooms;
    private final EquipmentRepository equipment;

    public ClassroomService(ClassroomRepository classrooms, EquipmentRepository equipment) {
        this.classrooms = classrooms;
        this.equipment = equipment;
    }

    public List<Classroom> listClassrooms() {
        return classrooms.findAll();
    }

    public List<Equipment> listEquipment() {
        return equipment.findAll();
    }

    public Classroom create(String name, int capacity, List<String> equipmentNames, boolean accessible) {
        return classrooms.save(new Classroom(UUID.randomUUID(), name, capacity,
                resolveEquipment(equipmentNames), accessible));
    }

    public Classroom update(UUID id, String name, int capacity, List<String> equipmentNames, boolean accessible) {
        Classroom classroom = new Classroom(id, name, capacity, resolveEquipment(equipmentNames), accessible);
        classrooms.update(classroom);
        return classroom;
    }

    public void delete(UUID id) {
        classrooms.deleteById(id);
    }

    private Set<Equipment> resolveEquipment(List<String> names) {
        List<Equipment> catalog = listEquipment();
        Set<Equipment> selected = new HashSet<>();
        for (String name : names) {
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Equipment names must not be blank.");
            }
            selected.add(catalog.stream()
                    .filter(item -> item.name().equalsIgnoreCase(name.strip()))
                    .findFirst()
                    .orElseThrow(() -> new EquipmentNotRegisteredException()));
        }
        return selected;
    }
}
