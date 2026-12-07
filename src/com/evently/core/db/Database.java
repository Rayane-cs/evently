package com.evently.core.db;

import com.evently.core.config.AppConfig;
import org.flywaydb.core.Flyway;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/** Creates the application database, applies migrations, and provides connections. */
public final class Database {
    private final AppConfig config;

    public Database(AppConfig config) {
        this.config = config;
    }

    public void initialize() throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                config.getServerUrl(), config.getUser(), config.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE IF NOT EXISTS `" + config.getDatabase() + "`");
        }

        Flyway.configure()
                .dataSource(config.getDatabaseUrl(), config.getUser(), config.getPassword())
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(
                config.getDatabaseUrl(), config.getUser(), config.getPassword());
    }
}
