package com.evently.registration.service;

import com.evently.registration.model.Registration;

/** Result of a registration operation that can fail validation. */
public record RegistrationOperationResult(
        Outcome outcome,
        Registration registration,
        String message) {

    public enum Outcome {
        SUCCESS,
        INVALID
    }

    public boolean successful() {
        return outcome == Outcome.SUCCESS;
    }

    public static RegistrationOperationResult success(Registration registration) {
        return new RegistrationOperationResult(Outcome.SUCCESS, registration, null);
    }

    public static RegistrationOperationResult success() {
        return new RegistrationOperationResult(Outcome.SUCCESS, null, null);
    }

    public static RegistrationOperationResult invalid(String message) {
        return new RegistrationOperationResult(Outcome.INVALID, null, message);
    }
}
