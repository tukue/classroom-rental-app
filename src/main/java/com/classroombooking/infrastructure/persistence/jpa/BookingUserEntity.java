package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

@Entity
@Table(name = "booking_users")
class BookingUserEntity {
    @Id
    @Column(name = "booking_user_id", nullable = false)
    UUID id;

    @Column(nullable = false, length = 200)
    String name;

    @Column(nullable = false, unique = true, length = 320)
    String email;

    protected BookingUserEntity() { }

    BookingUserEntity(UUID id, String name, String email) {
        this.id = id;
        this.name = name;
        this.email = email;
    }
}
