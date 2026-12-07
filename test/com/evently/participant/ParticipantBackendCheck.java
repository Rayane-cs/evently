package com.evently.participant;

import com.evently.core.DataChangeBus;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.participant.dao.ParticipantDao;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantOperationResult;
import com.evently.participant.service.ParticipantService;

import javax.swing.SwingUtilities;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Disposable integration check against a database created solely for this run. */
public final class ParticipantBackendCheck {
    private ParticipantBackendCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("ParticipantBackendCheck passed");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        AppConfig baseConfig = AppConfig.load();
        String databaseName = "evently_participant_test_"
                + UUID.randomUUID().toString().replace("-", "");
        if (!databaseName.matches("evently_participant_test_[a-f0-9]{32}")) {
            throw new IllegalStateException("Generated test database name is invalid.");
        }
        AppConfig testConfig = baseConfig.withDatabase(databaseName);
        boolean databaseCreated = false;
        try {
            createDatabase(baseConfig, databaseName);
            databaseCreated = true;

            Database database = new Database(testConfig);
            database.initialize();
            ParticipantDao dao = new ParticipantDao(database);
            ParticipantService service = new ParticipantService(dao);
            AtomicInteger notifications = new AtomicInteger();
            DataChangeBus.ChangeListener listener = type -> notifications.incrementAndGet();
            DataChangeBus.register(listener);
            try {
                verifyServiceAndDao(service, dao, database, notifications);
            } finally {
                DataChangeBus.unregister(listener);
                flushDataChangeBus();
            }
        } finally {
            if (databaseCreated) {
                dropDatabase(baseConfig, databaseName);
            }
        }
    }

    private static void verifyServiceAndDao(
            ParticipantService service, ParticipantDao dao, Database database,
            AtomicInteger notifications) throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        ParticipantOperationResult createdAResult = service.create(participant(
                null, "Amina", "O'Neil", "amina-" + suffix + "@example.com",
                "055 123-4567", "Organizer", "Northwind", "Notes"));
        require(createdAResult.successful(), "participant creation failed: " + createdAResult.errors());
        Participant participantA = createdAResult.participant();
        require(participantA.id() != null, "generated participant ID was not returned");
        require(participantA.phone().equals("0551234567"), "phone was not normalized");
        require(!participantA.toString().contains(participantA.email())
                        && !participantA.toString().contains(participantA.phone()),
                "participant toString exposed contact details");
        assertNotifications(notifications, 1);

        ParticipantOperationResult createdBResult = service.create(participant(
                null, "Mourad", "Benali", "mourad-" + suffix + "@example.com",
                "0667654321", null, null, null));
        require(createdBResult.successful(), "second participant creation failed");
        Participant participantB = createdBResult.participant();
        assertNotifications(notifications, 2);

        require(service.findById(participantA.id()).isPresent(), "participant lookup failed");
        require(dao.searchByFirstName("amina").stream().anyMatch(p -> p.id().equals(participantA.id())),
                "first-name search failed");
        require(dao.searchByLastName("o'ne").stream().anyMatch(p -> p.id().equals(participantA.id())),
                "last-name search failed");
        require(dao.searchByEmail("AMINA-" + suffix).stream()
                        .anyMatch(p -> p.id().equals(participantA.id())),
                "e-mail search failed");
        require(dao.searchByPhone("055 123-4567").stream()
                        .anyMatch(p -> p.id().equals(participantA.id())),
                "phone search failed");
        require(dao.searchByCompany("north").stream().anyMatch(p -> p.id().equals(participantA.id())),
                "company search failed");
        require(service.search("O'Neil").stream().anyMatch(p -> p.id().equals(participantA.id())),
                "combined search failed");
        require(service.listActiveParticipants().size() == 2, "active participant listing failed");
        require(service.countActiveParticipants() == 2, "active participant count failed");

        assertInvalid(service.create(participant(
                null, "", "Last", "missing-first-" + suffix + "@example.com",
                "0551234501", null, null, null)), "firstName", "required");
        assertInvalid(service.create(participant(
                null, "First", " ", "missing-last-" + suffix + "@example.com",
                "0551234502", null, null, null)), "lastName", "required");
        assertInvalid(service.create(participant(
                null, "First2", "Last", "invalid-name-" + suffix + "@example.com",
                "0551234503", null, null, null)), "firstName", "only letters");
        assertInvalid(service.create(participant(
                null, "First", "Last", "not-an-email",
                "0551234504", null, null, null)), "email", "valid");
        assertInvalid(service.create(participant(
                null, "First", "Last", "invalid-phone-" + suffix + "@example.com",
                "0451234567", null, null, null)), "phone", "Algerian");

        ParticipantOperationResult duplicateEmail = service.create(participant(
                null, "Dup", "Email", participantA.email(), "0551234591", null, null, null));
        assertInvalid(duplicateEmail, "email", "already in use");
        ParticipantOperationResult duplicatePhone = service.create(participant(
                null, "Dup", "Phone", "dup-phone-" + suffix + "@example.com",
                "055-123 4567", null, null, null));
        assertInvalid(duplicatePhone, "phone", "already in use");

        assertInvalid(service.create(participant(
                null, "F".repeat(81), "Last", "long-first-" + suffix + "@example.com",
                "0551234510", null, null, null)), "firstName", "80 characters");
        assertInvalid(service.create(participant(
                null, "First", "Last", "x".repeat(141) + "@example.com",
                "0551234511", null, null, null)), "email", "150 characters");
        assertInvalid(service.create(participant(
                null, "First", "Last", "long-phone-" + suffix + "@example.com",
                "0".repeat(21), null, null, null)), "phone", "20 characters");
        assertInvalid(service.create(participant(
                null, "First", "Last", "long-role-" + suffix + "@example.com",
                "0551234512", "R".repeat(81), null, null)), "role", "80 characters");
        assertInvalid(service.create(participant(
                null, "First", "Last", "long-company-" + suffix + "@example.com",
                "0551234513", null, "C".repeat(121), null)), "company", "120 characters");
        assertInvalid(service.create(participant(
                null, "First", "Last", "long-notes-" + suffix + "@example.com",
                "0551234514", null, null, "N".repeat(65_536))), "notes", "text limit");
        assertNotifications(notifications, 2);

        ParticipantOperationResult unchangedUpdate = service.update(participantA);
        require(unchangedUpdate.successful(), "update with unchanged email/phone failed");
        assertNotifications(notifications, 3);

        Participant updatedB = new Participant(
                participantB.id(), participantB.firstName(), participantB.lastName(),
                participantB.email(), participantB.phone(), "Coordinator", null, "Updated",
                false, participantB.createdAt(), participantB.updatedAt());
        ParticipantOperationResult updatedResult = service.update(updatedB);
        require(updatedResult.successful(), "participant update failed");
        require(updatedResult.participant().role().equals("Coordinator"), "updated role was not saved");
        assertNotifications(notifications, 4);

        assertInvalid(service.update(new Participant(
                participantB.id(), participantB.firstName(), participantB.lastName(),
                participantA.email(), participantB.phone(), participantB.role(), participantB.company(),
                participantB.notes(), false, participantB.createdAt(), participantB.updatedAt())),
                "email", "already in use");
        assertInvalid(service.update(new Participant(
                participantB.id(), participantB.firstName(), participantB.lastName(),
                participantB.email(), participantA.phone(), participantB.role(), participantB.company(),
                participantB.notes(), false, participantB.createdAt(), participantB.updatedAt())),
                "phone", "already in use");
        assertNotifications(notifications, 4);

        int eventId = addRegistration(database, participantA.id());
        require(service.archive(participantA.id()), "participant archive failed");
        assertNotifications(notifications, 5);
        require(service.findById(participantA.id()).isEmpty(), "archived participant remains findable");
        require(service.search(participantA.email()).stream()
                        .noneMatch(p -> p.id().equals(participantA.id())),
                "archived participant remains searchable");
        require(service.listActiveParticipants().stream()
                        .noneMatch(p -> p.id().equals(participantA.id())),
                "archived participant remains in active listing");
        require(service.countActiveParticipants() == 1, "archive did not reduce active count");
        require(registrationExists(database, eventId, participantA.id()),
                "archiving a participant removed its registration");
        require(!service.archive(participantA.id()), "archiving an archived participant succeeded");
        assertNotifications(notifications, 5);

        assertInvalid(service.create(participant(
                null, "Reuse", "Archived", participantA.email(), "0557654321", null, null, null)),
                "email", "already in use");
        assertNotifications(notifications, 5);
    }

    private static Participant participant(
            Integer id, String firstName, String lastName, String email, String phone,
            String role, String company, String notes) {
        return new Participant(
                id, firstName, lastName, email, phone, role, company, notes,
                false, null, null);
    }

    private static void assertInvalid(
            ParticipantOperationResult result, String field, String messagePart) {
        require(!result.successful(), "invalid participant operation unexpectedly succeeded");
        String message = result.errors().get(field);
        require(message != null && message.toLowerCase().contains(messagePart.toLowerCase()),
                "missing " + field + " validation error containing: " + messagePart);
    }

    private static void assertNotifications(AtomicInteger notifications, int expected)
            throws Exception {
        flushDataChangeBus();
        require(notifications.get() == expected,
                "expected " + expected + " notifications but got " + notifications.get());
    }

    private static void flushDataChangeBus() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static void createDatabase(AppConfig config, String databaseName) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                config.getServerUrl(), config.getUser(), config.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE `" + databaseName + "`");
        }
    }

    private static void dropDatabase(AppConfig config, String databaseName) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                config.getServerUrl(), config.getUser(), config.getPassword());
             Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE `" + databaseName + "`");
        }
    }

    private static int addRegistration(Database database, int participantId) throws SQLException {
        String categorySql = "SELECT id FROM categories ORDER BY id LIMIT 1";
        int categoryId;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(categorySql);
             ResultSet result = statement.executeQuery()) {
            if (!result.next()) {
                throw new SQLException("Test database has no seeded category.");
            }
            categoryId = result.getInt(1);
        }

        LocalDateTime start = LocalDateTime.now().plusDays(2).withSecond(0).withNano(0);
        int eventId;
        String eventSql = """
                INSERT INTO events
                (name, category_id, start_datetime, end_datetime, location, max_participants)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     eventSql, Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, "Participant backend test event");
            statement.setInt(2, categoryId);
            statement.setTimestamp(3, Timestamp.valueOf(start));
            statement.setTimestamp(4, Timestamp.valueOf(start.plusHours(1)));
            statement.setString(5, "Participant backend test room");
            statement.setInt(6, 5);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("Test event insert returned no ID.");
                }
                eventId = keys.getInt(1);
            }
        }

        String registrationSql = """
                INSERT INTO registrations (event_id, participant_id, status)
                VALUES (?, ?, 'REGISTERED')
                """;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(registrationSql)) {
            statement.setInt(1, eventId);
            statement.setInt(2, participantId);
            statement.executeUpdate();
        }
        return eventId;
    }

    private static boolean registrationExists(Database database, int eventId, int participantId)
            throws SQLException {
        String sql = "SELECT 1 FROM registrations WHERE event_id = ? AND participant_id = ?";
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, eventId);
            statement.setInt(2, participantId);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
