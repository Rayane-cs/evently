package com.evently.dashboard;

import com.evently.core.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Aggregated JDBC queries for dashboard statistics. */
public final class DashboardDao {
    private final Database database;

    public DashboardDao(Database database) {
        this.database = database;
    }

    public DashboardData load(LocalDateTime now) throws SQLException {
        YearMonth currentMonth = YearMonth.from(now);
        try (Connection connection = database.getConnection()) {
            long activeEvents = scalar(connection,
                    "SELECT COUNT(*) FROM events WHERE archived = 0");
            long upcomingEvents = scalar(connection,
                    "SELECT COUNT(*) FROM events "
                            + "WHERE archived = 0 AND cancelled = 0 AND start_datetime >= NOW()");
            long participants = scalar(connection,
                    "SELECT COUNT(*) FROM participants WHERE archived = 0");
            long eventsThisMonth = scalar(connection,
                    "SELECT COUNT(*) FROM events "
                            + "WHERE archived = 0 "
                            + "AND YEAR(start_datetime) = ? AND MONTH(start_datetime) = ?",
                    currentMonth.getYear(), currentMonth.getMonthValue());

            Map<String, Long> byCategory = new LinkedHashMap<>();
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT c.name, COUNT(e.id) event_count
                    FROM categories c
                    LEFT JOIN events e ON e.category_id = c.id AND e.archived = 0
                    GROUP BY c.id, c.name
                    ORDER BY c.id
                    """);
                 ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    byCategory.put(result.getString("name"), result.getLong("event_count"));
                }
            }

            Map<YearMonth, Long> byMonth = new LinkedHashMap<>();
            for (int month = 1; month <= 12; month++) {
                byMonth.put(YearMonth.of(currentMonth.getYear(), month), 0L);
            }
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT MONTH(start_datetime) month_number, COUNT(*) event_count
                    FROM events
                    WHERE archived = 0 AND YEAR(start_datetime) = ?
                    GROUP BY MONTH(start_datetime)
                    """)) {
                statement.setInt(1, currentMonth.getYear());
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        byMonth.put(
                                YearMonth.of(currentMonth.getYear(), result.getInt("month_number")),
                                result.getLong("event_count"));
                    }
                }
            }

            List<DashboardData.UpcomingEventSummary> upcoming = new ArrayList<>();
            try (PreparedStatement statement = connection.prepareStatement("""
                    SELECT e.id, e.name, c.name category_name, e.start_datetime,
                           e.end_datetime, e.location, e.max_participants, e.cancelled,
                           (SELECT COUNT(*) FROM registrations r
                            WHERE r.event_id = e.id
                              AND r.status IN ('REGISTERED', 'ATTENDED', 'ABSENT')) occupied
                    FROM events e
                    JOIN categories c ON c.id = e.category_id
                    WHERE e.archived = 0 AND e.cancelled = 0
                      AND e.start_datetime >= ?
                    ORDER BY e.start_datetime ASC, e.id ASC
                    LIMIT 4
                    """)) {
                statement.setTimestamp(1, Timestamp.valueOf(now));
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) {
                        LocalDateTime start = result.getTimestamp("start_datetime").toLocalDateTime();
                        LocalDateTime end = result.getTimestamp("end_datetime").toLocalDateTime();
                        String status = result.getBoolean("cancelled") ? "CANCELLED"
                                : now.isBefore(start) ? "UPCOMING"
                                : now.isBefore(end) ? "ONGOING" : "COMPLETED";
                        upcoming.add(new DashboardData.UpcomingEventSummary(
                                result.getInt("id"),
                                result.getString("name"),
                                result.getString("category_name"),
                                start,
                                result.getString("location"),
                                result.getLong("occupied"),
                                result.getInt("max_participants"),
                                status));
                    }
                }
            }
            return new DashboardData(activeEvents, upcomingEvents, participants,
                    eventsThisMonth, List.copyOf(upcoming), byCategory, byMonth);
        }
    }

    private long scalar(Connection connection, String sql, Object... parameters)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int index = 0; index < parameters.length; index++) {
                statement.setObject(index + 1, parameters[index]);
            }
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }
}
