package com.evently.dashboard;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/** Aggregated dashboard values loaded without Swing dependencies. */
public record DashboardData(
        long activeEventCount,
        long upcomingEventCount,
        long activeParticipantCount,
        long eventsThisMonth,
        List<UpcomingEventSummary> upcomingEvents,
        Map<String, Long> eventsByCategory,
        Map<YearMonth, Long> eventsByMonth) {

    public record UpcomingEventSummary(
            int eventId,
            String name,
            String category,
            LocalDateTime startDateTime,
            String location,
            long occupied,
            int maxParticipants,
            String status) {
    }
}
