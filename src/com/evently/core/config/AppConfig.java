package com.evently.core.config;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Loads database settings from config/db.properties. */
public final class AppConfig {
    private final String host;
    private final int port;
    private final String database;
    private final String user;
    private final String password;

    private AppConfig(Properties properties) {
        host = required(properties, "host");
        port = Integer.parseInt(required(properties, "port"));
        database = required(properties, "database");
        user = required(properties, "user");
        password = properties.getProperty("password", "");
        if (!database.matches("[A-Za-z0-9_]+")) {
            throw new IllegalArgumentException("Database name may contain only letters, numbers, and underscores.");
        }
    }

    public static AppConfig load() throws IOException {
        Properties properties = new Properties();
        Path configPath = Path.of("config", "db.properties");
        if (Files.notExists(configPath)) {
            try {
                Files.copy(Path.of("config", "db.properties.example"), configPath);
            } catch (FileAlreadyExistsException exception) {
                if (!Files.isRegularFile(configPath)) {
                    throw exception;
                }
            }
        }
        try (InputStream input = Files.newInputStream(configPath)) {
            properties.load(input);
        }
        return new AppConfig(properties);
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public String getDatabase() {
        return database;
    }

    public String getUser() {
        return user;
    }

    public String getPassword() {
        return password;
    }

    /** Returns a copy of this configuration using a different database name. */
    public AppConfig withDatabase(String database) {
        Properties properties = new Properties();
        properties.setProperty("host", host);
        properties.setProperty("port", Integer.toString(port));
        properties.setProperty("database", database);
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        return new AppConfig(properties);
    }

    public String getServerUrl() {
        return "jdbc:mariadb://" + host + ":" + port + "/?sslMode=disable";
    }

    public String getDatabaseUrl() {
        return "jdbc:mariadb://" + host + ":" + port + "/" + database + "?sslMode=disable";
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing required database setting: " + key);
        }
        return value.trim();
    }
}
