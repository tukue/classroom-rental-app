package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "bookings")
class BookingEntity {
    @Id
    @Column(name = "booking_id", nullable = false)
    UUID id;

    @Column(name = "customer_id", nullable = false)
    UUID customerId;

    @Column(name = "booking_user_id", nullable = false)
    UUID bookingUserId;

    @Column(name = "classroom_id", nullable = false)
    UUID classroomId;

    @Column(name = "starts_at", nullable = false)
    OffsetDateTime startsAt;

    @Column(name = "ends_at", nullable = false)
    OffsetDateTime endsAt;

    @Column(columnDefinition = "text")
    String comments;

    @Column(name = "created_by_username", length = 254)
    String createdByUsername;

    @Column(nullable = false)
    String status = "ACTIVE";

    @jakarta.persistence.Version
    @Column(nullable = false)
    long version;

    @Column(name = "changed_by_username", length = 254)
    String changedByUsername;

    void cancel(String actor) {
        status = "CANCELLED";
        changedByUsername = actor;
    }

    void reschedule(UUID room, OffsetDateTime start, OffsetDateTime end, String actor) {
        classroomId = room;
        startsAt = start;
        endsAt = end;
        changedByUsername = actor;
    }

    protected BookingEntity() { }
}
