package com.evently.registration.service;

import com.evently.registration.model.Registration;

/** Result of a registration operation that can fail validation. */
public record RegistrationOperationResult(
        Outcome outcome,
        Registration registration,
        String message) {

    public enum Outcome {
        SUCCESS,
        INVALID,
        WAITLIST_CONFIRMATION_REQUIRED
    }

    public boolean successful() {
        return outcome == Outcome.SUCCESS;
    }

    public boolean requiresWaitlistConfirmation() {
        return outcome == Outcome.WAITLIST_CONFIRMATION_REQUIRED;
    }

    public static RegistrationOperationResult success(Registration registration) {
        return new RegistrationOperationResult(Outcome.SUCCESS, registration, null);
    }

    public static RegistrationOperationResult success() {
        return new RegistrationOperationResult(Outcome.SUCCESS, null, null);
    }

    public static RegistrationOperationResult success(String message) {
        return new RegistrationOperationResult(Outcome.SUCCESS, null, message);
    }

    public static RegistrationOperationResult invalid(String message) {
        return new RegistrationOperationResult(Outcome.INVALID, null, message);
    }

    public static RegistrationOperationResult waitlistConfirmationRequired() {
        return new RegistrationOperationResult(
                Outcome.WAITLIST_CONFIRMATION_REQUIRED,
                null,
                "The event is full. Add the participant to the waiting list?");
    }
}
