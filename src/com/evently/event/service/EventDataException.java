package com.evently.event.service;

/** Friendly database exception wrapper for event operations. */
public class EventDataException extends RuntimeException {
    public EventDataException(String message) {
        super(message);
    }

    public EventDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
