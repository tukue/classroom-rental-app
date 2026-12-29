package com.classroombooking.infrastructure.persistence.jpa;

import jakarta.persistence.*;
import java.util.*;

@Entity
@Table(name = "booking_series")
class BookingSeriesEntity {
    @Id @Column(name = "series_id") UUID id;
    @Column(nullable = false) String frequency;
    @Column(name = "occurrence_count", nullable = false) int count;
    @Column(name = "time_zone", nullable = false) String timeZone;
    @ElementCollection
    @CollectionTable(name = "booking_series_occurrences", joinColumns = @JoinColumn(name = "series_id"))
    @OrderColumn(name = "occurrence_index")
    @Column(name = "booking_id")
    List<UUID> bookingIds = new ArrayList<>();
    protected BookingSeriesEntity() { }
}
