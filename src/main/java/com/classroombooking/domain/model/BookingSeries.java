package com.classroombooking.domain.model;

import java.util.List;
import java.util.UUID;

public record BookingSeries(UUID id, RecurrenceRule recurrence, List<UUID> bookingIds) {
    public BookingSeries { bookingIds = List.copyOf(bookingIds); }
}
