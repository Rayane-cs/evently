package com.evently.registration.model;

import java.time.LocalDateTime;

/** Registration linking a participant to an event. */
public record Registration(
        Integer id,
        Integer eventId,
        Integer participantId,
        RegistrationStatus status,
        LocalDateTime registeredAt) {
}
