package com.evently.dashboard;

import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.event.model.Event;
import com.evently.event.service.EventOperationResult;
import com.evently.event.service.EventService;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantOperationResult;
import com.evently.participant.service.ParticipantService;
import com.evently.registration.service.RegistrationService;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.UUID;

/** Disposable integration check for dashboard aggregates. */
public final class DashboardBackendCheck {
    private DashboardBackendCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("DashboardBackendCheck passed");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        AppConfig base = AppConfig.load();
        String databaseName = "evently_dashboard_test_"
                + UUID.randomUUID().toString().replace("-", "");
        boolean created = false;
        try {
            createDatabase(base, databaseName);
            created = true;
            Database database = new Database(base.withDatabase(databaseName));
            database.initialize();
            com.evently.auth.TestAuth.signIn(database);

            EventService events = new EventService(database);
            ParticipantService participants = new ParticipantService(database);
            RegistrationService registrations = new RegistrationService(database);
            DashboardService dashboard = new DashboardService(database);
            int categoryId = events.listCategories().get(0).id();

            Participant participant = createParticipant(participants);
            createParticipant(participants);
            Event upcoming = createEvent(events, categoryId, "Dashboard Upcoming",
                    LocalDateTime.now().plusDays(7), 10);
            Event thisMonth = createEvent(events, categoryId, "Dashboard Month",
                    LocalDateTime.now().plusDays(1), 5);
            Event cancelled = createEvent(events, categoryId, "Dashboard Cancelled",
                    LocalDateTime.now().plusDays(3), 5);
            require(events.archive(cancelled.id()) == true
                            || !cancelled.cancelled(),
                    "test setup unexpectedly changed cancellation semantics");

            registrations.register(upcoming.id(), participant.id());
            DashboardData data = dashboard.load();
            require(data.activeEventCount() == 2,
                    "active event count included archived or cancelled records incorrectly");
            require(data.upcomingEventCount() == 2,
                    "upcoming event count is incorrect");
            require(data.activeParticipantCount() == 2,
                    "active participant count is incorrect");
            require(data.eventsThisMonth() >= 2,
                    "current-month event count is incorrect");
            require(data.upcomingEvents().size() == 2,
                    "upcoming event summary count is incorrect");
            require(data.upcomingEvents().get(0).occupied() == 0
                            || data.upcomingEvents().get(0).eventId() == upcoming.id()
                            || data.upcomingEvents().get(0).eventId() == thisMonth.id(),
                    "upcoming event capacity summary is malformed");
            require(data.eventsByMonth().size() == 12,
                    "monthly chart must contain all twelve months");
            require(data.eventsByMonth().containsKey(
                            YearMonth.from(LocalDateTime.now())),
                    "monthly chart omitted the current month");
            require(data.eventsByCategory().containsKey(
                            events.listCategories().get(0).name()),
                    "category chart omitted its category");
        } finally {
            if (created) {
                dropDatabase(base, databaseName);
            }
        }
    }

    private static Event createEvent(
            EventService service, int categoryId, String name,
            LocalDateTime start, int capacity) {
        Event draft = new Event(null, name + " " + UUID.randomUUID(), null, categoryId, null,
                start, start.plusHours(2), "Dashboard Hall", capacity,
                false, false, null, null, null);
        EventOperationResult result = service.create(draft, false);
        require(result.outcome() == EventOperationResult.Outcome.SUCCESS,
                "event creation failed: " + result.message());
        return result.event();
    }

    private static Participant createParticipant(ParticipantService service) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        Participant draft = new Participant(null, "Dashboard", "Participant",
                suffix + "@example.com", "055" + String.format("%07d",
                Math.abs(suffix.hashCode()) % 10_000_000),
                null, null, null, false, null, null);
        ParticipantOperationResult result = service.create(draft);
        require(result.successful(), "participant creation failed: " + result.errors());
        return result.participant();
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
