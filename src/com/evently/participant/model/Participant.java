package com.evently.participant.model;

import java.time.LocalDateTime;

/** Participant persisted by the participant feature. */
public record Participant(
        Integer id,
        String firstName,
        String lastName,
        String email,
        String phone,
        String role,
        String company,
        String notes,
        boolean archived,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    @Override
    public String toString() {
        return "Participant[id=" + id + "]";
    }
}
