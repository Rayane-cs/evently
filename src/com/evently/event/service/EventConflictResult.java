package com.evently.event.service;

/** Result of an event location and time conflict check. */
public record EventConflictResult(boolean conflict, String normalizedLocation) {
    public static EventConflictResult none(String normalizedLocation) {
        return new EventConflictResult(false, normalizedLocation);
    }

    public static EventConflictResult detected(String normalizedLocation) {
        return new EventConflictResult(true, normalizedLocation);
    }
}
