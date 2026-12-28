package com.classroombooking.application.booking;

public final class BookingNotFoundException extends RuntimeException {
    public BookingNotFoundException() { super("Booking not found."); }
}
