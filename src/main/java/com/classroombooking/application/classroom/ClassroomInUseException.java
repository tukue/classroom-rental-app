package com.classroombooking.application.classroom;

/** Bookings prevent deleting a classroom. */
public final class ClassroomInUseException extends RuntimeException {
    public ClassroomInUseException() {
        super("A classroom with bookings cannot be deleted.");
    }
}
