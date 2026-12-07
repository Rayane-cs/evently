package com.evently.event.model;

import java.time.LocalDateTime;

/** Event persisted by the event feature. */
public record Event(
        Integer id,
        String name,
        String description,
        int categoryId,
        String categoryName,
        LocalDateTime startDateTime,
        LocalDateTime endDateTime,
        String location,
        int maxParticipants,
        boolean cancelled,
        boolean archived,
        Integer createdBy,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    public EventStatus getStatus(LocalDateTime now) {
        return EventStatus.from(cancelled, startDateTime, endDateTime, now);
    }

    public EventStatus getStatus() {
        return getStatus(LocalDateTime.now());
    }
}
