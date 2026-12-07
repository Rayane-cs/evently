package com.evently.registration.service;

/** Friendly database exception wrapper for registration operations. */
public class RegistrationDataException extends RuntimeException {
    public RegistrationDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
