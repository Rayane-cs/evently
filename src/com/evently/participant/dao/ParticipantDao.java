package com.evently.participant.dao;

import com.evently.core.db.Database;
import com.evently.participant.model.Participant;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** JDBC access for participant records. */
public final class ParticipantDao {
    private static final String SELECT_PARTICIPANTS = """
            SELECT id, first_name, last_name, email, phone, role, company, notes,
                   archived, created_at, updated_at
            FROM participants
            """;

    private final Database database;

    public ParticipantDao(Database database) {
        this.database = database;
    }

    public int insert(Participant participant) throws SQLException {
        String sql = """
                INSERT INTO participants
                (first_name, last_name, email, phone, role, company, notes, archived)
                VALUES (?, ?, ?, ?, ?, ?, ?, 0)
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     sql, Statement.RETURN_GENERATED_KEYS)) {
            bindFields(statement, participant);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getInt(1);
                }
            }
        }
        throw new SQLException("Participant insert succeeded but no generated ID was returned.");
    }

    public boolean update(Participant participant) throws SQLException {
        if (participant.id() == null) {
            return false;
        }
        String sql = """
                UPDATE participants
                SET first_name = ?, last_name = ?, email = ?, phone = ?, role = ?, company = ?, notes = ?
                WHERE id = ? AND archived = 0
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            bindFields(statement, participant);
            statement.setInt(8, participant.id());
            if (statement.executeUpdate() == 1) {
                return true;
            }
        }
        return findById(participant.id()).isPresent();
    }

    public boolean archive(long id) throws SQLException {
        String sql = "UPDATE participants SET archived = 1 WHERE id = ? AND archived = 0";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            return statement.executeUpdate() == 1;
        }
    }

    public Optional<Participant> findById(long id) throws SQLException {
        String sql = SELECT_PARTICIPANTS + " WHERE id = ? AND archived = 0";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public Optional<Participant> findByIdIncludingArchived(long id) throws SQLException {
        String sql = SELECT_PARTICIPANTS + " WHERE id = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public Optional<Participant> findByIdForUpdate(Connection connection, long id) throws SQLException {
        String sql = SELECT_PARTICIPANTS + " WHERE id = ? AND archived = 0 FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public List<Participant> search(String query) throws SQLException {
        String sql = SELECT_PARTICIPANTS + """
                 WHERE archived = 0
                   AND (LOWER(first_name) LIKE LOWER(?)
                     OR LOWER(last_name) LIKE LOWER(?)
                     OR LOWER(CONCAT(first_name, ' ', last_name)) LIKE LOWER(?)
                     OR LOWER(email) LIKE LOWER(?)
                     OR REPLACE(REPLACE(phone, ' ', ''), '-', '') LIKE ?
                     OR LOWER(company) LIKE LOWER(?))
                 ORDER BY last_name, first_name, id
                """;
        String term = query == null ? "" : query.trim();
        String pattern = "%" + term + "%";
        String phonePattern = "%" + term.replace(" ", "").replace("-", "") + "%";
        List<Participant> participants = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pattern);
            statement.setString(2, pattern);
            statement.setString(3, pattern);
            statement.setString(4, pattern);
            statement.setString(5, phonePattern);
            statement.setString(6, pattern);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    participants.add(map(result));
                }
            }
        }
        return participants;
    }

    public List<Participant> searchByFirstName(String firstName) throws SQLException {
        return searchBy(
                SELECT_PARTICIPANTS + """
                         WHERE archived = 0 AND LOWER(first_name) LIKE LOWER(?)
                         ORDER BY last_name, first_name, id
                        """,
                firstName);
    }

    public List<Participant> searchByLastName(String lastName) throws SQLException {
        return searchBy(
                SELECT_PARTICIPANTS + """
                         WHERE archived = 0 AND LOWER(last_name) LIKE LOWER(?)
                         ORDER BY last_name, first_name, id
                        """,
                lastName);
    }

    public List<Participant> searchByEmail(String email) throws SQLException {
        return searchBy(
                SELECT_PARTICIPANTS + """
                         WHERE archived = 0 AND LOWER(email) LIKE LOWER(?)
                         ORDER BY last_name, first_name, id
                        """,
                email);
    }

    public List<Participant> searchByPhone(String phone) throws SQLException {
        String sql = SELECT_PARTICIPANTS + """
                 WHERE archived = 0 AND REPLACE(REPLACE(phone, ' ', ''), '-', '') LIKE ?
                 ORDER BY last_name, first_name, id
                """;
        String pattern = "%" + normalizePhoneSearch(phone) + "%";
        return searchByPattern(sql, pattern);
    }

    public List<Participant> searchByCompany(String company) throws SQLException {
        return searchBy(
                SELECT_PARTICIPANTS + """
                         WHERE archived = 0 AND LOWER(company) LIKE LOWER(?)
                         ORDER BY last_name, first_name, id
                        """,
                company);
    }

    public List<Participant> listActive() throws SQLException {
        String sql = SELECT_PARTICIPANTS
                + " WHERE archived = 0 ORDER BY last_name, first_name, id";
        List<Participant> participants = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                participants.add(map(result));
            }
        }
        return participants;
    }

    public long countActive() throws SQLException {
        String sql = "SELECT COUNT(*) FROM participants WHERE archived = 0";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            result.next();
            return result.getLong(1);
        }
    }

    public boolean emailExists(String email, Long excludedId) throws SQLException {
        String sql = excludedId == null
                ? "SELECT 1 FROM participants WHERE LOWER(email) = LOWER(?) LIMIT 1"
                : "SELECT 1 FROM participants WHERE LOWER(email) = LOWER(?) AND id <> ? LIMIT 1";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, email);
            if (excludedId != null) {
                statement.setLong(2, excludedId);
            }
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    public boolean phoneExists(String phone, Long excludedId) throws SQLException {
        String sql = excludedId == null
                ? """
                  SELECT 1 FROM participants
                  WHERE REPLACE(REPLACE(phone, ' ', ''), '-', '') = ? LIMIT 1
                  """
                : """
                  SELECT 1 FROM participants
                  WHERE REPLACE(REPLACE(phone, ' ', ''), '-', '') = ? AND id <> ? LIMIT 1
                  """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, normalizePhoneSearch(phone));
            if (excludedId != null) {
                statement.setLong(2, excludedId);
            }
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private List<Participant> searchBy(String sql, String query) throws SQLException {
        return searchByPattern(sql, "%" + (query == null ? "" : query.trim()) + "%");
    }

    private List<Participant> searchByPattern(String sql, String pattern) throws SQLException {
        List<Participant> participants = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, pattern);
            try (ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    participants.add(map(result));
                }
            }
        }
        return participants;
    }

    private static void bindFields(PreparedStatement statement, Participant participant)
            throws SQLException {
        statement.setString(1, participant.firstName());
        statement.setString(2, participant.lastName());
        statement.setString(3, participant.email());
        statement.setString(4, participant.phone());
        statement.setString(5, participant.role());
        statement.setString(6, participant.company());
        statement.setString(7, participant.notes());
    }

    private static String normalizePhoneSearch(String phone) {
        return phone == null ? "" : phone.replace(" ", "").replace("-", "");
    }

    private static Participant map(ResultSet result) throws SQLException {
        Timestamp createdAt = result.getTimestamp("created_at");
        Timestamp updatedAt = result.getTimestamp("updated_at");
        return new Participant(
                result.getInt("id"),
                result.getString("first_name"),
                result.getString("last_name"),
                result.getString("email"),
                result.getString("phone"),
                result.getString("role"),
                result.getString("company"),
                result.getString("notes"),
                result.getBoolean("archived"),
                createdAt == null ? null : createdAt.toLocalDateTime(),
                updatedAt == null ? null : updatedAt.toLocalDateTime());
    }
}
