package com.evently.registration;

import com.evently.core.DataChangeBus;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.event.model.Event;
import com.evently.event.service.EventOperationResult;
import com.evently.event.service.EventService;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantOperationResult;
import com.evently.participant.service.ParticipantService;
import com.evently.registration.model.Registration;
import com.evently.registration.model.RegistrationStatus;
import com.evently.registration.service.RegistrationDataException;
import com.evently.registration.service.RegistrationOperationResult;
import com.evently.registration.service.RegistrationService;

import javax.swing.SwingUtilities;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Disposable integration checks for registration transactions and waitlists. */
public final class RegistrationBackendCheck {
    private static final AtomicInteger PHONE_COUNTER = new AtomicInteger();

    private RegistrationBackendCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("RegistrationBackendCheck passed");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        AppConfig baseConfig = AppConfig.load();
        String databaseName = "evently_registration_test_"
                + UUID.randomUUID().toString().replace("-", "");
        if (!databaseName.matches("evently_registration_test_[a-f0-9]{32}")) {
            throw new IllegalStateException("Generated test database name is invalid.");
        }
        boolean databaseCreated = false;
        try {
            createDatabase(baseConfig, databaseName);
            databaseCreated = true;
            Database database = new Database(baseConfig.withDatabase(databaseName));
            database.initialize();
            com.evently.auth.TestAuth.signIn(database);

            EventService events = new EventService(database);
            ParticipantService participants = new ParticipantService(database);
            RegistrationService registrations = new RegistrationService(database);
            int categoryId = events.listCategories().get(0).id();
            AtomicInteger registrationNotifications = new AtomicInteger();
            DataChangeBus.ChangeListener listener = type -> {
                if (type == DataChangeBus.ChangeType.REGISTRATION_CHANGED) {
                    registrationNotifications.incrementAndGet();
                }
            };
            DataChangeBus.register(listener);
            try {
                verifyFifoAndCapacity(events, participants, registrations, categoryId,
                        registrationNotifications);
                verifyCancellationHistory(events, participants, registrations, categoryId, database);
                verifyArchivedWaitlistEntry(events, participants, registrations, categoryId,
                        registrationNotifications);
                verifyRollback(events, participants, registrations, categoryId,
                        database, registrationNotifications);
                verifyCapacityTriggers(events, participants, registrations, categoryId, database);
                verifyConcurrentCapacity(events, participants, registrations, categoryId,
                        registrationNotifications);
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

    private static void verifyFifoAndCapacity(
            EventService events, ParticipantService participants, RegistrationService registrations,
            int categoryId, AtomicInteger notifications) throws Exception {
        Event event = createEvent(events, categoryId, 1);
        Participant first = createParticipant(participants);
        Participant second = createParticipant(participants);
        Participant third = createParticipant(participants);

        Registration firstRegistration = register(registrations, event, first);
        int beforeWaitlistPrompt = notificationCount(notifications);
        RegistrationOperationResult waitlistPrompt =
                registrations.register(event.id(), second.id(), false);
        require(waitlistPrompt.requiresWaitlistConfirmation(),
                "full event did not request waitlist confirmation");
        require(registrations.listByEvent(event.id()).size() == 1,
                "registration was inserted before waitlist confirmation");
        require(notificationCount(notifications) == beforeWaitlistPrompt,
                "waitlist confirmation prompt published a change notification");
        Registration secondRegistration = register(registrations, event, second);
        Registration thirdRegistration = register(registrations, event, third);
        require(firstRegistration.status() == RegistrationStatus.REGISTERED, "first participant did not get a seat");
        require(secondRegistration.status() == RegistrationStatus.WAITLISTED, "second participant was not waitlisted");
        require(thirdRegistration.status() == RegistrationStatus.WAITLISTED, "third participant was not waitlisted");
        require(registrations.countOccupied(event.id()) == 1, "occupied seat count is incorrect");

        int beforeDuplicate = notificationCount(notifications);
        RegistrationOperationResult duplicate = registrations.register(event.id(), first.id());
        require(!duplicate.successful() && duplicate.message().contains("already registered"),
                "duplicate registration was not rejected clearly");
        require(notificationCount(notifications) == beforeDuplicate,
                "failed duplicate registration published a notification");

        RegistrationOperationResult cancellation = registrations.cancel(firstRegistration.id());
        successful(cancellation, "cancel first registration");
        require(cancellation.message().contains("promoted"),
                "seat cancellation did not report waitlist promotion");
        require(registrations.findById(firstRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.CANCELLED,
                "seat cancellation did not preserve the registration history");
        require(registrations.findById(secondRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.REGISTERED,
                "earliest waitlisted participant was not promoted first");
        require(registrations.findById(thirdRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.WAITLISTED,
                "later waitlisted participant was promoted out of order");

        Event updated = withCapacity(event, 3);
        EventOperationResult capacityIncrease = events.update(updated, false);
        require(capacityIncrease.outcome() == EventOperationResult.Outcome.SUCCESS,
                "capacity increase failed: " + capacityIncrease.message());
        require(registrations.findById(thirdRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.REGISTERED,
                "capacity increase did not promote the remaining waitlisted participant");

        EventOperationResult capacityDecrease = events.update(withCapacity(
                capacityIncrease.event(), 1), false);
        require(capacityDecrease.outcome() == EventOperationResult.Outcome.INVALID
                        && capacityDecrease.message().contains("current registered attendance"),
                "capacity decrease below occupied seats was not rejected");

        successful(registrations.markAttendance(secondRegistration.id(), RegistrationStatus.ATTENDED),
                "mark attendance");
        successful(registrations.markAttendance(thirdRegistration.id(), RegistrationStatus.ABSENT),
                "mark absence");
        require(registrations.countByEventAndStatus(event.id(), RegistrationStatus.ATTENDED) == 1,
                "attended status count is incorrect");
        require(registrations.countByEventAndStatus(event.id(), RegistrationStatus.ABSENT) == 1,
                "absent status count is incorrect");
        require(registrations.countOccupied(event.id()) == 2,
                "attendance statuses were not counted as occupied seats");
        require(registrations.listByEvent(event.id()).size() == 3,
                "cancelled registration history was not retained");
        flushDataChangeBus();

        Participant archivedParticipant = createParticipant(participants);
        require(participants.archive(archivedParticipant.id()), "participant archive failed");
        RegistrationOperationResult archivedRegistration =
                registrations.register(event.id(), archivedParticipant.id());
        require(!archivedRegistration.successful()
                        && archivedRegistration.message().contains("Active participant"),
                "archived participant was allowed to register");
    }

    private static void verifyCancellationHistory(
            EventService events, ParticipantService participants,
            RegistrationService registrations, int categoryId, Database database) throws Exception {
        Event event = createEvent(events, categoryId, 1);
        Participant seated = createParticipant(participants);
        Participant waitlisted = createParticipant(participants);
        Registration seatedRegistration = register(registrations, event, seated);
        Registration waitingRegistration = register(registrations, event, waitlisted);

        RegistrationOperationResult waitingCancellation =
                registrations.cancel(waitingRegistration.id());
        successful(waitingCancellation, "cancel waitlisted registration");
        require(waitingCancellation.message().equals("Registration cancelled."),
                "waitlist cancellation incorrectly reported a seat promotion");
        require(registrations.findById(waitingRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.CANCELLED,
                "waitlist cancellation did not preserve history");
        require(registrations.countOccupied(event.id()) == 1,
                "cancelling a waitlisted registration changed occupied capacity");

        successful(registrations.cancel(seatedRegistration.id()), "cancel seated registration");
        require(registrations.findById(seatedRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.CANCELLED,
                "seat cancellation did not preserve history");
        require(registrations.countOccupied(event.id()) == 0,
                "cancelled registration still occupies an event seat");
        RegistrationOperationResult rejoined = registrations.register(event.id(), waitlisted.id());
        require(rejoined.successful()
                        && rejoined.registration().status() == RegistrationStatus.REGISTERED,
                "participant could not register again after cancellation");
        require(registrations.listByEvent(event.id()).size() == 3,
                "re-registration removed prior cancellation history");

        boolean duplicateRejected = false;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     INSERT INTO registrations (event_id, participant_id, status)
                     VALUES (?, ?, 'WAITLISTED')
                     """)) {
            statement.setInt(1, event.id());
            statement.setInt(2, waitlisted.id());
            statement.executeUpdate();
        } catch (SQLException expected) {
            duplicateRejected = true;
        }
        require(duplicateRejected,
                "database allowed a second active registration after preserving cancelled history");
    }

    private static void verifyArchivedWaitlistEntry(
            EventService events, ParticipantService participants, RegistrationService registrations,
            int categoryId, AtomicInteger notifications) throws Exception {
        Event event = createEvent(events, categoryId, 1);
        Participant first = createParticipant(participants);
        Participant archivedWaitlisted = createParticipant(participants);
        Participant activeWaitlisted = createParticipant(participants);
        Registration firstRegistration = register(registrations, event, first);
        Registration archivedRegistration = register(registrations, event, archivedWaitlisted);
        Registration activeRegistration = register(registrations, event, activeWaitlisted);
        require(participants.archive(archivedWaitlisted.id()), "waitlisted participant archive failed");
        require(participants.findByIdIncludingArchived(archivedWaitlisted.id())
                        .map(Participant::archived).orElse(false),
                "archived participant details were not available for historical registrations");

        successful(registrations.cancel(firstRegistration.id()), "cancel full event registration");
        require(registrations.findById(activeRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.REGISTERED,
                "eligible participant behind archived waitlist entry was not promoted");
        require(registrations.findById(archivedRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.WAITLISTED,
                "archived waitlist entry should retain its history");
        flushDataChangeBus();
        require(notificationCount(notifications) > 0, "registration change notifications were not emitted");
    }

    private static void verifyRollback(
            EventService events, ParticipantService participants, RegistrationService registrations,
            int categoryId, Database database, AtomicInteger notifications) throws Exception {
        Event event = createEvent(events, categoryId, 1);
        Participant seated = createParticipant(participants);
        Participant waiting = createParticipant(participants);
        Registration seatedRegistration = register(registrations, event, seated);
        Registration waitingRegistration = register(registrations, event, waiting);
        try (Connection connection = database.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE TRIGGER test_fail_waitlist_promotion
                    BEFORE UPDATE ON registrations
                    FOR EACH ROW
                    BEGIN
                        IF OLD.status = 'WAITLISTED' AND NEW.status = 'REGISTERED' THEN
                            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'forced promotion failure';
                        END IF;
                    END
                    """);
        }

        int beforeFailure = notificationCount(notifications);
        boolean failed = false;
        try {
            registrations.cancel(seatedRegistration.id());
        } catch (RegistrationDataException expected) {
            failed = true;
        } finally {
            try (Connection connection = database.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("DROP TRIGGER test_fail_waitlist_promotion");
            }
        }
        require(failed, "forced waitlist promotion failure did not reach the caller");
        require(registrations.findById(seatedRegistration.id()).isPresent(),
                "failed cancellation was not rolled back");
        require(registrations.findById(waitingRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.WAITLISTED,
                "failed promotion changed the waitlist status");
        flushDataChangeBus();
        require(notificationCount(notifications) == beforeFailure,
                "rolled-back cancellation published a notification");
    }

    private static void verifyCapacityTriggers(
            EventService events, ParticipantService participants, RegistrationService registrations,
            int categoryId, Database database) throws Exception {
        Event event = createEvent(events, categoryId, 1);
        Participant seated = createParticipant(participants);
        Participant waiting = createParticipant(participants);
        Registration seatedRegistration = register(registrations, event, seated);
        Registration waitingRegistration = register(registrations, event, waiting);

        boolean insertRejected = false;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO registrations (event_id, participant_id, status) VALUES (?, ?, 'REGISTERED')")) {
            statement.setInt(1, event.id());
            statement.setInt(2, waiting.id());
            statement.executeUpdate();
        } catch (SQLException expected) {
            insertRejected = true;
        }
        require(insertRejected, "database trigger allowed an over-capacity registration insert");

        boolean updateRejected = false;
        try (Connection connection = database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "UPDATE registrations SET status = 'REGISTERED' WHERE id = ?")) {
            statement.setInt(1, waitingRegistration.id());
            statement.executeUpdate();
        } catch (SQLException expected) {
            updateRejected = true;
        }
        require(updateRejected, "database trigger allowed an over-capacity registration update");
        require(registrations.findById(seatedRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.REGISTERED,
                "database trigger test altered the seated registration");
        require(registrations.findById(waitingRegistration.id()).orElseThrow().status()
                        == RegistrationStatus.WAITLISTED,
                "database trigger did not preserve the waitlist row");
    }

    private static void verifyConcurrentCapacity(
            EventService events, ParticipantService participants, RegistrationService registrations,
            int categoryId, AtomicInteger notifications) throws Exception {
        Event event = createEvent(events, categoryId, 2);
        List<Participant> concurrentParticipants = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            concurrentParticipants.add(createParticipant(participants));
        }

        int before = notificationCount(notifications);
        CountDownLatch ready = new CountDownLatch(concurrentParticipants.size());
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(concurrentParticipants.size());
        try {
            List<Future<RegistrationOperationResult>> results = new ArrayList<>();
            for (Participant participant : concurrentParticipants) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return registrations.register(event.id(), participant.id());
                }));
            }
            ready.await();
            start.countDown();
            int registered = 0;
            int waitlisted = 0;
            for (Future<RegistrationOperationResult> future : results) {
                RegistrationOperationResult result = future.get();
                require(result.successful(), "concurrent registration failed: " + result.message());
                if (result.registration().status() == RegistrationStatus.REGISTERED) {
                    registered++;
                } else if (result.registration().status() == RegistrationStatus.WAITLISTED) {
                    waitlisted++;
                }
            }
            require(registered == 2 && waitlisted == 6,
                    "concurrent registrations exceeded or under-filled event capacity");
            flushDataChangeBus();
            require(notificationCount(notifications) == before + concurrentParticipants.size(),
                    "successful concurrent registrations did not publish one notification each");
        } finally {
            executor.shutdownNow();
        }
    }

    private static Registration register(
            RegistrationService service, Event event, Participant participant) throws Exception {
        RegistrationOperationResult result = service.register(event.id(), participant.id());
        require(result.successful(), "registration failed: " + result.message());
        flushDataChangeBus();
        return result.registration();
    }

    private static void successful(RegistrationOperationResult result, String operation) {
        require(result.successful(), operation + " failed: " + result.message());
    }

    private static Event createEvent(EventService service, int categoryId, int capacity) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime start = LocalDateTime.now().plusDays(2).withNano(0);
        Event draft = new Event(null, "Registration " + suffix, null, categoryId, null,
                start, start.plusHours(2), "Test location " + suffix, capacity,
                false, false, null, null, null);
        EventOperationResult result = service.create(draft, false);
        require(result.outcome() == EventOperationResult.Outcome.SUCCESS,
                "test event creation failed: " + result.message());
        return result.event();
    }

    private static Event withCapacity(Event event, int capacity) {
        return new Event(event.id(), event.name(), event.description(), event.categoryId(),
                event.categoryName(), event.startDateTime(), event.endDateTime(), event.location(),
                capacity, event.cancelled(), event.archived(), event.createdBy(),
                event.createdAt(), event.updatedAt());
    }

    private static Participant createParticipant(ParticipantService service) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String phone = "055" + String.format("%07d", PHONE_COUNTER.incrementAndGet());
        Participant draft = new Participant(null, "Test", "Participant", suffix + "@example.com",
                phone, null, null, null, false, null, null);
        ParticipantOperationResult result = service.create(draft);
        require(result.successful(), "test participant creation failed: " + result.errors());
        return result.participant();
    }

    private static int notificationCount(AtomicInteger notifications) throws Exception {
        flushDataChangeBus();
        return notifications.get();
    }

    private static void flushDataChangeBus() throws Exception {
        if (!SwingUtilities.isEventDispatchThread()) {
            SwingUtilities.invokeAndWait(() -> { });
        }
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

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
