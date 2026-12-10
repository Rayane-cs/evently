package com.evently.registration.dao;

import com.evently.core.db.Database;
import com.evently.registration.model.Registration;
import com.evently.registration.model.RegistrationStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** JDBC access for event registrations. */
public final class RegistrationDao {
    private static final String SELECT_REGISTRATIONS = """
            SELECT id, event_id, participant_id, status, registered_at
            FROM registrations
            """;

    private final Database database;

    public RegistrationDao(Database database) {
        this.database = database;
    }

    public Optional<Registration> findById(long id) throws SQLException {
        try (Connection connection = database.getConnection()) {
            return findById(connection, id);
        }
    }

    public List<Registration> listByEvent(int eventId) throws SQLException {
        return list(SELECT_REGISTRATIONS
                + " WHERE event_id = ? ORDER BY registered_at, id", eventId);
    }

    public List<Registration> listByParticipant(int participantId) throws SQLException {
        return list(SELECT_REGISTRATIONS
                + " WHERE participant_id = ? ORDER BY registered_at, id", participantId);
    }

    public List<Registration> listByEventAndStatus(int eventId, RegistrationStatus status)
            throws SQLException {
        String sql = SELECT_REGISTRATIONS
                + " WHERE event_id = ? AND status = ? ORDER BY registered_at, id";
        List<Registration> registrations = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            statement.setString(2, status.name());
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    registrations.add(map(result));
                }
            }
        }
        return registrations;
    }

    public long countByEventAndStatus(int eventId, RegistrationStatus status) throws SQLException {
        try (Connection connection = database.getConnection()) {
            return countByEventAndStatus(connection, eventId, status);
        }
    }

    public long countOccupied(int eventId) throws SQLException {
        try (Connection connection = database.getConnection()) {
            return countOccupied(connection, eventId);
        }
    }

    public Registration insert(Connection connection, int eventId, int participantId,
                                RegistrationStatus status) throws SQLException {
        String sql = """
                INSERT INTO registrations (event_id, participant_id, status)
                VALUES (?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(
                sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setInt(1, eventId);
            statement.setInt(2, participantId);
            statement.setString(3, status.name());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return findById(connection, keys.getLong(1)).orElseThrow(
                            () -> new SQLException("Inserted registration could not be read back."));
                }
            }
        }
        throw new SQLException("Registration insert succeeded but no generated ID was returned.");
    }

    public Optional<Registration> findById(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_REGISTRATIONS + " WHERE id = ?")) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public Optional<Registration> findByIdForUpdate(Connection connection, long id)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_REGISTRATIONS + " WHERE id = ? FOR UPDATE")) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public Optional<Registration> findByEventAndParticipant(
            Connection connection, int eventId, int participantId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                SELECT_REGISTRATIONS
                        + " WHERE event_id = ? AND participant_id = ? AND status <> 'CANCELLED'")) {
            statement.setInt(1, eventId);
            statement.setInt(2, participantId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public long countByEventAndStatus(
            Connection connection, int eventId, RegistrationStatus status) throws SQLException {
        String sql = "SELECT COUNT(*) FROM registrations WHERE event_id = ? AND status = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            statement.setString(2, status.name());
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    public long countOccupied(Connection connection, int eventId) throws SQLException {
        String sql = """
                SELECT COUNT(*) FROM registrations
                WHERE event_id = ? AND status IN ('REGISTERED', 'ATTENDED', 'ABSENT')
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getLong(1);
            }
        }
    }

    public Optional<Registration> findEarliestActiveWaitlisted(
            Connection connection, int eventId) throws SQLException {
        String sql = """
                SELECT r.id, r.event_id, r.participant_id, r.status, r.registered_at
                FROM registrations r
                JOIN participants p ON p.id = r.participant_id
                WHERE r.event_id = ? AND r.status = 'WAITLISTED' AND p.archived = 0
                ORDER BY r.registered_at, r.id
                LIMIT 1 FOR UPDATE
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public boolean updateStatus(Connection connection, long id, RegistrationStatus status)
            throws SQLException {
        String sql = "UPDATE registrations SET status = ? WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status.name());
            statement.setLong(2, id);
            return statement.executeUpdate() == 1;
        }
    }

    public boolean delete(Connection connection, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "DELETE FROM registrations WHERE id = ?")) {
            statement.setLong(1, id);
            return statement.executeUpdate() == 1;
        }
    }

    private List<Registration> list(String sql, int id) throws SQLException {
        List<Registration> registrations = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    registrations.add(map(result));
                }
            }
        }
        return registrations;
    }

    private static Registration map(ResultSet result) throws SQLException {
        Timestamp registeredAt = result.getTimestamp("registered_at");
        return new Registration(
                result.getInt("id"),
                result.getInt("event_id"),
                result.getInt("participant_id"),
                RegistrationStatus.valueOf(result.getString("status")),
                registeredAt.toLocalDateTime());
    }
}
