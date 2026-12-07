package com.evently.event.model;

import java.time.LocalDateTime;
import java.util.Locale;

/** Status of an event, derived consistently from dates and cancellation state. */
public enum EventStatus {
    UPCOMING,
    ONGOING,
    COMPLETED,
    CANCELLED;

    public static EventStatus from(boolean cancelled, LocalDateTime start, LocalDateTime end,
                                    LocalDateTime now) {
        if (cancelled) {
            return CANCELLED;
        }
        if (now.isBefore(start)) {
            return UPCOMING;
        }
        if (!now.isAfter(end)) {
            return ONGOING;
        }
        return COMPLETED;
    }

    public static EventStatus fromDatabaseText(String value) {
        if (value == null) {
            return null;
        }
        return valueOf(value.trim().toUpperCase(Locale.ROOT));
    }
}
