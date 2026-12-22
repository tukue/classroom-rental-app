package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "equipment")
class EquipmentEntity {
    @Id
    @Column(name = "equipment_id", nullable = false)
    UUID id;

    @Column(nullable = false, unique = true, length = 100)
    String name;

    protected EquipmentEntity() { }

    EquipmentEntity(UUID id, String name) {
        this.id = id;
        this.name = name;
    }
}
