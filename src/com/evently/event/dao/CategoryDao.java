package com.evently.event.dao;

import com.evently.core.db.Database;
import com.evently.event.model.Category;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** JDBC access for the fixed event categories. */
public final class CategoryDao {
    private final Database database;

    public CategoryDao(Database database) {
        this.database = database;
    }

    public Optional<Category> findById(int id) throws SQLException {
        String sql = "SELECT id, name, color_hex FROM categories WHERE id = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, id);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? Optional.of(map(result)) : Optional.empty();
            }
        }
    }

    public List<Category> findAll() throws SQLException {
        String sql = "SELECT id, name, color_hex FROM categories ORDER BY id";
        List<Category> categories = new ArrayList<>();
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                categories.add(map(result));
            }
        }
        return categories;
    }

    private static Category map(ResultSet result) throws SQLException {
        return new Category(
                result.getInt("id"),
                result.getString("name"),
                result.getString("color_hex"));
    }
}
