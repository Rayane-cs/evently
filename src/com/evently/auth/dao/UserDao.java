package com.evently.auth.dao;

import com.evently.auth.model.Role;
import com.evently.auth.model.User;
import com.evently.core.db.Database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Optional;

/** JDBC access for authentication users. */
public final class UserDao {
    private final Database database;

    public UserDao(Database database) {
        this.database = database;
    }

    public Optional<User> findByUsernameOrEmail(String value) throws SQLException {
        String sql = """
                SELECT id, username, email, password_hash, full_name, role, active, created_at
                FROM users
                WHERE LOWER(username) = LOWER(?) OR LOWER(email) = LOWER(?)
                LIMIT 1
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, value);
            statement.setString(2, value);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result, true)) : Optional.empty();
            }
        }
    }

    public Optional<User> findById(int id) throws SQLException {
        String sql = """
                SELECT id, username, email, password_hash, full_name, role, active, created_at
                FROM users WHERE id = ?
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result, false)) : Optional.empty();
            }
        }
    }

    public User insert(String username, String email, String passwordHash,
                       String fullName, Role role) throws SQLException {
        String sql = """
                INSERT INTO users (username, email, password_hash, full_name, role, active)
                VALUES (?, ?, ?, ?, ?, 1)
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     sql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, username);
            statement.setString(2, email);
            statement.setString(3, passwordHash);
            statement.setString(4, fullName);
            statement.setString(5, role.name());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return findById(keys.getInt(1)).orElseThrow(
                            () -> new SQLException("Created user could not be read back."));
                }
            }
        }
        throw new SQLException("User insert succeeded but no generated ID was returned.");
    }

    public boolean hasAdministrator() throws SQLException {
        String sql = "SELECT 1 FROM users WHERE role = 'ADMIN' AND active = 1 LIMIT 1";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            return result.next();
        }
    }

    public Optional<String> passwordHash(String usernameOrEmail) throws SQLException {
        String sql = """
                SELECT password_hash FROM users
                WHERE LOWER(username) = LOWER(?) OR LOWER(email) = LOWER(?)
                LIMIT 1
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, usernameOrEmail);
            statement.setString(2, usernameOrEmail);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(result.getString(1)) : Optional.empty();
            }
        }
    }

    private static User map(ResultSet result, boolean includeHash) throws SQLException {
        Timestamp created = result.getTimestamp("created_at");
        return new User(
                result.getInt("id"),
                result.getString("username"),
                result.getString("email"),
                result.getString("full_name"),
                Role.valueOf(result.getString("role")),
                result.getBoolean("active"),
                created == null ? null : created.toLocalDateTime());
    }
}
