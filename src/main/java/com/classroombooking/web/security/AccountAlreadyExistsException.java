package com.classroombooking.web.security;

/** Raised when an account email is already registered. */
public class AccountAlreadyExistsException extends RuntimeException {
    public AccountAlreadyExistsException() {
        super("An account with that email already exists.");
    }
}
