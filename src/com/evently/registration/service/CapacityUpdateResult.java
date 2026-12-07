package com.evently.registration.service;

import com.evently.event.model.Event;

/** Result of an event capacity update coordinated with its registrations. */
public record CapacityUpdateResult(
        boolean successful,
        Event event,
        int promotedCount,
        String message) {

    public static CapacityUpdateResult success(Event event, int promotedCount) {
        return new CapacityUpdateResult(true, event, promotedCount, null);
    }

    public static CapacityUpdateResult invalid(String message) {
        return new CapacityUpdateResult(false, null, 0, message);
    }
}
