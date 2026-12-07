package com.evently.participant.service;

/** Friendly database exception wrapper for participant operations. */
public class ParticipantDataException extends RuntimeException {
    public ParticipantDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
