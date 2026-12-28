package com.classroombooking.domain.model;

import java.time.OffsetDateTime;

/** A booking snapshot with its revision and audit metadata. */
public record BookingRevision(Booking booking, String status, long version, String event,
                              String changedByUsername, OffsetDateTime changedAt) { }
