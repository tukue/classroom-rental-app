package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "classrooms")
class ClassroomEntity {
    @Id
    @Column(name = "classroom_id", nullable = false)
    UUID id;

    @Column(nullable = false, unique = true, length = 100)
    String name;

    @Column(name = "seating_capacity", nullable = false)
    int seatingCapacity;

    @Column(nullable = false)
    boolean accessible;

    @Version
    @Column(nullable = false)
    long version;

    @ManyToMany
    @JoinTable(name = "classroom_equipment",
            joinColumns = @JoinColumn(name = "classroom_id"),
            inverseJoinColumns = @JoinColumn(name = "equipment_id"))
    Set<EquipmentEntity> equipment = new HashSet<>();

    protected ClassroomEntity() { }

    ClassroomEntity(UUID id, String name, int seatingCapacity, boolean accessible) {
        this.id = id;
        this.name = name;
        this.seatingCapacity = seatingCapacity;
        this.accessible = accessible;
    }
}
