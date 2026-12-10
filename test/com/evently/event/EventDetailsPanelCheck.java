package com.evently.event;

import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.ThemeManager;
import com.evently.event.model.Event;
import com.evently.event.service.EventOperationResult;
import com.evently.event.service.EventService;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantOperationResult;
import com.evently.participant.service.ParticipantService;
import com.evently.registration.model.Registration;
import com.evently.registration.service.RegistrationOperationResult;
import com.evently.registration.service.RegistrationService;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JProgressBar;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.JTable;
import java.awt.event.ActionEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Disposable integration checks for the event details panel. */
public final class EventDetailsPanelCheck {
    private static final AtomicInteger PHONE_COUNTER = new AtomicInteger();

    private EventDetailsPanelCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("EventDetailsPanelCheck passed");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        AppConfig baseConfig = AppConfig.load();
        String databaseName = "evently_details_test_"
                + UUID.randomUUID().toString().replace("-", "");
        if (!databaseName.matches("evently_details_test_[a-f0-9]{32}")) {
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
            Event event = createEvent(events, categoryId);
            Participant seated = createParticipant(participants);
            Participant archivedWaitlisted = createParticipant(participants);
            Registration seatedRegistration = register(registrations, event, seated);
            Registration waitlistedRegistration = register(
                    registrations, event, archivedWaitlisted);
            require(participants.archive(archivedWaitlisted.id()),
                    "could not archive waitlisted participant");

            AtomicInteger closeCalls = new AtomicInteger();
            EventDetailsPanel[] panelRef = new EventDetailsPanel[1];
            SwingUtilities.invokeAndWait(() -> {
                ThemeManager themeManager = new ThemeManager();
                themeManager.installSavedTheme();
                panelRef[0] = new EventDetailsPanel(
                        themeManager, events, participants, registrations, closeCalls::incrementAndGet);
                panelRef[0].showEvent(event.id());
            });
            EventDetailsPanel panel = panelRef[0];
            try {
                waitForRows(panel, 1, 1);
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        JLabel name = field(panel, "eventName", JLabel.class);
                        JProgressBar capacity = field(panel, "capacity", JProgressBar.class);
                        JTable waitlisted = field(panel, "waitlistedTable", JTable.class);
                        require(name.getText().equals(event.name()),
                                "event details did not show the selected event");
                        require(capacity.getValue() == 1 && capacity.getMaximum() == 1,
                                "occupied capacity was not rendered");
                        require(waitlisted.getValueAt(0, 0).toString().contains("(Archived)"),
                                "archived waitlisted participant was not identified in history");

                        KeyStroke escape = KeyStroke.getKeyStroke("ESCAPE");
                        Object actionName = panel.getInputMap(
                                JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).get(escape);
                        Action action = panel.getActionMap().get(actionName);
                        require(action != null, "Escape is not bound to the close action");
                        action.actionPerformed(new ActionEvent(panel, ActionEvent.ACTION_PERFORMED, "escape"));
                        require(closeCalls.get() == 1, "Escape did not request the details panel to close");
                    } catch (Exception exception) {
                        throw new RuntimeException(exception);
                    }
                });

                require(registrations.cancel(seatedRegistration.id()).successful(),
                        "could not cancel the seated registration");
                waitForRows(panel, 0, 1);
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        JProgressBar capacity = field(panel, "capacity", JProgressBar.class);
                        require(capacity.getValue() == 0,
                                "registration change did not refresh the occupied capacity");
                    } catch (Exception exception) {
                        throw new RuntimeException(exception);
                    }
                });
            } finally {
                SwingUtilities.invokeAndWait(panel::dispose);
            }
            require(registrations.findById(waitlistedRegistration.id()).isPresent(),
                    "the historical waitlist registration was lost");
        } finally {
            if (databaseCreated) {
                dropDatabase(baseConfig, databaseName);
            }
        }
    }

    private static Event createEvent(EventService service, int categoryId) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime start = LocalDateTime.now().plusDays(2).withNano(0);
        Event draft = new Event(null, "Details " + suffix, null, categoryId, null,
                start, start.plusHours(2), "Details location " + suffix, 1,
                false, false, null, null, null);
        EventOperationResult result = service.create(draft, false);
        require(result.outcome() == EventOperationResult.Outcome.SUCCESS,
                "test event creation failed: " + result.message());
        return result.event();
    }

    private static Participant createParticipant(ParticipantService service) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        Participant draft = new Participant(null, "Details", "Participant",
                suffix + "@example.com", "055" + String.format("%07d", PHONE_COUNTER.incrementAndGet()),
                null, null, null, false, null, null);
        ParticipantOperationResult result = service.create(draft);
        require(result.successful(), "test participant creation failed: " + result.errors());
        return result.participant();
    }

    private static Registration register(
            RegistrationService service, Event event, Participant participant) {
        RegistrationOperationResult result = service.register(event.id(), participant.id());
        require(result.successful(), "registration failed: " + result.message());
        return result.registration();
    }

    private static void waitForRows(
            EventDetailsPanel panel, int expectedRegistered, int expectedWaitlisted) throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            int[] counts = new int[2];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    Object registered = field(panel, "registeredModel", Object.class);
                    Object waitlisted = field(panel, "waitlistedModel", Object.class);
                    counts[0] = rowCount(registered);
                    counts[1] = rowCount(waitlisted);
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });
            if (counts[0] == expectedRegistered && counts[1] == expectedWaitlisted) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Event details did not load expected registration groups.");
    }

    private static int rowCount(Object model) throws Exception {
        Method method = model.getClass().getDeclaredMethod("getRowCount");
        method.setAccessible(true);
        return (int) method.invoke(model);
    }

    private static <T> T field(Object owner, String name, Class<T> type) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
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
