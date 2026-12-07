package com.classroombooking.application.classroom;

/** The requested classroom no longer exists. */
public final class ClassroomNotFoundException extends IllegalArgumentException {
    public ClassroomNotFoundException() {
        super("Classroom not found.");
    }
}
