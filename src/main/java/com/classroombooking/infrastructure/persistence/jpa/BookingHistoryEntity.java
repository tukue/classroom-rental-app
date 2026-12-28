package com.classroombooking.infrastructure.persistence.jpa;

import com.classroombooking.domain.model.Booking;
import com.classroombooking.domain.model.BookingRevision;
import jakarta.persistence.*;
import java.io.Serializable;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

@Entity
@Immutable
@Table(name = "booking_history")
@IdClass(BookingHistoryEntity.Key.class)
class BookingHistoryEntity {
    @Id @Column(name = "booking_id") UUID id;
    @Id long version;
    String event;
    @Column(name = "changed_at") OffsetDateTime changedAt;
    @Column(name = "changed_by_username") String changedByUsername;
    @Column(name = "customer_id") UUID customerId;
    @Column(name = "booking_user_id") UUID bookingUserId;
    @Column(name = "classroom_id") UUID classroomId;
    @Column(name = "starts_at") OffsetDateTime startsAt;
    @Column(name = "ends_at") OffsetDateTime endsAt;
    @Column(columnDefinition = "text") String comments;
    @Column(name = "created_by_username") String createdByUsername;
    String status;

    protected BookingHistoryEntity() { }

    BookingRevision revision() {
        return new BookingRevision(new Booking(id, customerId, bookingUserId, classroomId,
                startsAt, endsAt, comments, createdByUsername), status, version, event,
                changedByUsername, changedAt);
    }

    public record Key(UUID id, long version) implements Serializable { }
}
