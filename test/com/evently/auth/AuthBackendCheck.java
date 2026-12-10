package com.evently.auth;

import com.evently.auth.service.AuthResult;
import com.evently.auth.service.AuthService;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.event.model.Event;
import com.evently.event.service.EventOperationResult;
import com.evently.event.service.EventService;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.UUID;

/** Disposable authentication and event-ownership integration check. */
public final class AuthBackendCheck {
    private AuthBackendCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("AuthBackendCheck passed");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        AppConfig base = AppConfig.load();
        String databaseName = "evently_auth_test_"
                + UUID.randomUUID().toString().replace("-", "");
        boolean created = false;
        try {
            createDatabase(base, databaseName);
            created = true;
            Database database = new Database(base.withDatabase(databaseName));
            database.initialize();
            AuthService auth = new AuthService(database);

            AuthResult admin = auth.registerAdministrator(
                    "authadmin", "authadmin@example.com", "AdminPassword123!", "Auth Admin");
            require(admin.successful(), "administrator setup failed");
            AuthResult organizerOne = auth.registerOrganizer(
                    "organizer1", "organizer1@example.com", "Organizer123!", "Organizer One");
            AuthResult organizerTwo = auth.registerOrganizer(
                    "organizer2", "organizer2@example.com", "Organizer123!", "Organizer Two");
            require(organizerOne.successful() && organizerTwo.successful(),
                    "organizer registration failed");
            require(!auth.registerOrganizer(
                            "organizer1", "another@example.com",
                            "Organizer123!", "Duplicate Organizer").successful(),
                    "duplicate organizer username was accepted");

            require(auth.login("organizer1", "wrong".toCharArray()).successful() == false,
                    "incorrect password was accepted");
            require(auth.login("unknown@example.com", "Organizer123!".toCharArray()).successful() == false,
                    "unknown account was accepted");
            AuthResult signedIn = auth.login("organizer1", "Organizer123!".toCharArray());
            require(signedIn.successful(), "valid login failed");

            EventService events = new EventService(database);
            int categoryId = events.listCategories().get(0).id();
            Event event = createEvent(events, categoryId, "Organizer Owned");
            require(event.createdBy().equals(organizerOne.user().id()),
                    "new event was not associated with organizer");

            require(auth.login("organizer2", "Organizer123!".toCharArray()).successful(),
                    "second organizer login failed");
            try (Connection connection = database.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.executeUpdate(
                        "UPDATE users SET active = 0 WHERE username = 'organizer2'");
            }
            require(!auth.login("organizer2", "Organizer123!".toCharArray()).successful(),
                    "inactive organizer account was accepted");
            Event draft = new Event(event.id(), "Unauthorized Edit", event.description(),
                    event.categoryId(), event.categoryName(), event.startDateTime(),
                    event.endDateTime(), event.location(), event.maxParticipants(),
                    event.cancelled(), event.archived(), event.createdBy(),
                    event.createdAt(), event.updatedAt());
            EventOperationResult denied = events.update(draft, false);
            require(denied.outcome() == EventOperationResult.Outcome.INVALID,
                    "organizer edited another organizer event");

            require(auth.login("authadmin", "AdminPassword123!".toCharArray()).successful(),
                    "administrator login failed");
            EventOperationResult allowed = events.update(draft, false);
            require(allowed.outcome() == EventOperationResult.Outcome.SUCCESS,
                    "administrator could not edit another organizer event");

            auth.logout();
            require(!Session.isAuthenticated(), "logout did not clear session");
            require(events.create(draft, false).outcome()
                            == EventOperationResult.Outcome.INVALID,
                    "logged-out user could create an event");
        } finally {
            Session.logout();
            if (created) {
                dropDatabase(base, databaseName);
            }
        }
    }

    private static Event createEvent(
            EventService events, int categoryId, String name) {
        LocalDateTime start = LocalDateTime.now().plusDays(5).withNano(0);
        Event draft = new Event(null, name, "Auth test", categoryId, null,
                start, start.plusHours(2), "Auth Room", 10,
                false, false, null, null, null);
        EventOperationResult result = events.create(draft, false);
        require(result.outcome() == EventOperationResult.Outcome.SUCCESS,
                "event creation failed");
        return result.event();
    }

    private static void createDatabase(AppConfig config, String databaseName)
            throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                config.getServerUrl(), config.getUser(), config.getPassword());
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("CREATE DATABASE " + databaseName
                    + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
        }
    }

    private static void dropDatabase(AppConfig config, String databaseName)
            throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                config.getServerUrl(), config.getUser(), config.getPassword());
             Statement statement = connection.createStatement()) {
            statement.executeUpdate("DROP DATABASE IF EXISTS " + databaseName);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
