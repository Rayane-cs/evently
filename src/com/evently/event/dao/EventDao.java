package com.evently.event.dao;

import com.evently.core.db.Database;
import com.evently.event.model.Category;
import com.evently.event.model.Event;
import com.evently.event.model.EventStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** JDBC access for event records. */
public final class EventDao {
    private final Database database;

    public EventDao(Database database) {
        this.database = database;
    }

    public int insert(Event event) throws SQLException {
        String sql = """
                INSERT INTO events
                (name, description, category_id, start_datetime, end_datetime, location,
                 max_participants, cancelled, archived, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?)
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindCore(statement, event);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Event insert succeeded but no generated ID was returned.");
    }

    public boolean update(Event event) throws SQLException {
        if (event.id() == null) {
            return false;
        }
        try (Connection connection = database.getConnection()) {
            return update(connection, event);
        }
    }

    public boolean update(Connection connection, Event event) throws SQLException {
        if (event.id() == null) {
            return false;
        }
        String sql = """
                UPDATE events
                SET name = ?, description = ?, category_id = ?, start_datetime = ?, end_datetime = ?,
                    location = ?, max_participants = ?, cancelled = ?
                WHERE id = ? AND archived = 0
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindCore(statement, event);
            statement.setInt(9, event.id());
            return statement.executeUpdate() == 1;
        }
    }

    public Optional<Event> findByIdForUpdate(Connection connection, int eventId) throws SQLException {
        String sql = baseSelect() + " WHERE e.id = ? FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public Optional<Event> findById(Connection connection, int eventId) throws SQLException {
        String sql = baseSelect() + " WHERE e.id = ? AND e.archived = 0";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public boolean archive(int eventId) throws SQLException {
        String sql = "UPDATE events SET archived = 1 WHERE id = ? AND archived = 0";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            return statement.executeUpdate() == 1;
        }
    }

    public Optional<Event> findById(int eventId) throws SQLException {
        String sql = baseSelect() + " WHERE e.id = ? AND e.archived = 0";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public Optional<Event> findByIdIncludingArchived(int eventId) throws SQLException {
        String sql = baseSelect() + " WHERE e.id = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public List<Event> search(String name, Integer categoryId, EventStatus status) throws SQLException {
        String sql = baseSelect() + """
                 WHERE e.archived = 0
                   AND (? IS NULL OR LOWER(e.name) LIKE LOWER(?))
                   AND (? IS NULL OR e.category_id = ?)
                   AND (? IS NULL OR
                        (CASE
                            WHEN e.cancelled = 1 THEN 'CANCELLED'
                            WHEN NOW() < e.start_datetime THEN 'UPCOMING'
                            WHEN NOW() <= e.end_datetime THEN 'ONGOING'
                            ELSE 'COMPLETED'
                         END) = ?)
                 ORDER BY e.start_datetime ASC, e.id ASC
                """;
        List<Event> events = new ArrayList<>();
        String namePattern = name == null || name.isBlank() ? null : "%" + name.trim() + "%";
        String statusText = status == null ? null : status.name();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, namePattern);
            statement.setString(2, namePattern);
            if (categoryId == null) {
                statement.setNull(3, java.sql.Types.INTEGER);
                statement.setNull(4, java.sql.Types.INTEGER);
            } else {
                statement.setInt(3, categoryId);
                statement.setInt(4, categoryId);
            }
            statement.setString(5, statusText);
            statement.setString(6, statusText);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    events.add(map(result));
                }
            }
        }
        return events;
    }

    public List<Event> listUpcoming() throws SQLException {
        String sql = baseSelect()
                + " WHERE e.archived = 0 AND e.cancelled = 0 AND e.start_datetime >= NOW()"
                + " ORDER BY e.start_datetime ASC, e.id ASC";
        List<Event> events = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                events.add(map(result));
            }
        }
        return events;
    }

    public boolean hasConflict(String location, java.time.LocalDateTime start,
                               java.time.LocalDateTime end, Integer excludedEventId) throws SQLException {
        String sql = """
                SELECT 1 FROM events
                WHERE archived = 0 AND cancelled = 0
                  AND LOWER(REPLACE(location, ' ', '')) = ?
                  AND start_datetime < ? AND end_datetime > ?
                  AND (? IS NULL OR id <> ?)
                LIMIT 1
                """;
        String normalizedLocation = location == null
                ? ""
                : location.toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizedLocation);
            statement.setTimestamp(2, Timestamp.valueOf(end));
            statement.setTimestamp(3, Timestamp.valueOf(start));
            if (excludedEventId == null) {
                statement.setNull(4, java.sql.Types.INTEGER);
                statement.setNull(5, java.sql.Types.INTEGER);
            } else {
                statement.setInt(4, excludedEventId);
                statement.setInt(5, excludedEventId);
            }
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    public Map<YearMonth, Long> countByMonth() throws SQLException {
        String sql = """
                SELECT DATE_FORMAT(start_datetime, '%Y-%m') month_key, COUNT(*) event_count
                FROM events
                WHERE archived = 0
                GROUP BY DATE_FORMAT(start_datetime, '%Y-%m')
                ORDER BY month_key
                """;
        Map<YearMonth, Long> resultMap = new LinkedHashMap<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                resultMap.put(YearMonth.parse(result.getString("month_key")),
                        result.getLong("event_count"));
            }
        }
        return resultMap;
    }

    public Map<String, Long> countByCategory() throws SQLException {
        String sql = """
                SELECT c.name, COUNT(e.id) event_count
                FROM categories c
                LEFT JOIN events e ON e.category_id = c.id AND e.archived = 0
                GROUP BY c.id, c.name
                ORDER BY c.id
                """;
        Map<String, Long> resultMap = new LinkedHashMap<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                resultMap.put(result.getString("name"), result.getLong("event_count"));
            }
        }
        return resultMap;
    }

    private void bindCore(PreparedStatement statement, Event event) throws SQLException {
        statement.setString(1, event.name());
        statement.setString(2, event.description());
        statement.setInt(3, event.categoryId());
        statement.setTimestamp(4, Timestamp.valueOf(event.startDateTime()));
        statement.setTimestamp(5, Timestamp.valueOf(event.endDateTime()));
        statement.setString(6, event.location());
        statement.setInt(7, event.maxParticipants());
        statement.setBoolean(8, event.cancelled());
        if (event.createdBy() == null) {
            statement.setNull(9, java.sql.Types.INTEGER);
        } else {
            statement.setInt(9, event.createdBy());
        }
    }

    private String baseSelect() {
        return """
                SELECT e.id, e.name, e.description, e.category_id, c.name category_name,
                       e.start_datetime, e.end_datetime, e.location, e.max_participants,
                       e.cancelled, e.archived, e.created_by, e.created_at, e.updated_at
                FROM events e
                JOIN categories c ON c.id = e.category_id
                """;
    }

    private static Event map(ResultSet result) throws SQLException {
        return new Event(
                result.getInt("id"),
                result.getString("name"),
                result.getString("description"),
                result.getInt("category_id"),
                result.getString("category_name"),
                result.getTimestamp("start_datetime").toLocalDateTime(),
                result.getTimestamp("end_datetime").toLocalDateTime(),
                result.getString("location"),
                result.getInt("max_participants"),
                result.getBoolean("cancelled"),
                result.getBoolean("archived"),
                (Integer) result.getObject("created_by"),
                result.getTimestamp("created_at").toLocalDateTime(),
                result.getTimestamp("updated_at").toLocalDateTime());
    }
}
