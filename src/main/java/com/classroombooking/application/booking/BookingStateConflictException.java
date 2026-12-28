package com.classroombooking.application.booking;

/** Indicates that the current booking state disallows the requested transition. */
public final class BookingStateConflictException extends RuntimeException {
    public BookingStateConflictException() { super("Cancelled bookings cannot be changed."); }
}
