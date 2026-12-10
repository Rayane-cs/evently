package com.evently.registration.model;

/** Status values persisted for an event registration. */
public enum RegistrationStatus {
    REGISTERED,
    WAITLISTED,
    ATTENDED,
    ABSENT,
    CANCELLED;

    public boolean occupiesSeat() {
        return this == REGISTERED || this == ATTENDED || this == ABSENT;
    }
}
