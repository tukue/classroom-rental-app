package com.classroombooking.application.persistence;

/** A web record changed concurrently while this update was being persisted. */
public final class ConcurrentUpdateException extends RuntimeException {
    public ConcurrentUpdateException() {
        super("This record changed while you were editing it. Reload the latest data and retry.");
    }

    public ConcurrentUpdateException(Throwable cause) {
        super("This record changed while you were editing it. Reload the latest data and retry.", cause);
    }
}
