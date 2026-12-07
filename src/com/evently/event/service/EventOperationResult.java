package com.evently.event.service;

import com.evently.event.model.Event;

/** Structured result for event create and update operations. */
public record EventOperationResult(
        Outcome outcome,
        Event event,
        String message,
        EventConflictResult conflict) {

    public enum Outcome {
        SUCCESS,
        INVALID,
        CONFLICT
    }

    public static EventOperationResult success(Event event) {
        return new EventOperationResult(Outcome.SUCCESS, event, null, null);
    }

    public static EventOperationResult invalid(String message) {
        return new EventOperationResult(Outcome.INVALID, null, message, null);
    }

    public static EventOperationResult conflict(Event event, EventConflictResult conflict) {
        return new EventOperationResult(
                Outcome.CONFLICT,
                event,
                "This event conflicts with another event at the same location.",
                conflict);
    }
}
