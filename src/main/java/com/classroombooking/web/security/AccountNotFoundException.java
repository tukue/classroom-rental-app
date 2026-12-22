package com.classroombooking.web.security;

/** Raised when an account cannot be found. */
public class AccountNotFoundException extends RuntimeException {
    public AccountNotFoundException() {
        super("Staff account not found.");
    }
}
