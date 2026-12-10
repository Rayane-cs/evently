package com.evently.participant;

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
import com.evently.registration.model.RegistrationStatus;
import com.evently.registration.service.RegistrationOperationResult;
import com.evently.registration.service.RegistrationService;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.table.TableRowSorter;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Disposable integration checks for participant event management. */
public final class ParticipantEventsDialogCheck {
    private static final AtomicInteger PHONE_COUNTER = new AtomicInteger();

    private ParticipantEventsDialogCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("ParticipantEventsDialogCheck passed");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        AppConfig baseConfig = AppConfig.load();
        String databaseName = "evently_participant_events_test_"
                + UUID.randomUUID().toString().replace("-", "");
        if (!databaseName.matches("evently_participant_events_test_[a-f0-9]{32}")) {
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
            Participant participant = createParticipant(participants);
            Event event = createEvent(events, categoryId, "Participant Events", 2);
            Event waitlistEvent = createEvent(events, categoryId, "Waitlist History", 1);
            Registration seated = register(registrations, event, participant);
            Participant blocker = createParticipant(participants);
            register(registrations, waitlistEvent, blocker);
            Registration waitlistEntry = register(registrations, waitlistEvent, participant);

            ParticipantEventsDialog[] dialogRef = new ParticipantEventsDialog[1];
            SwingUtilities.invokeAndWait(() -> {
                ThemeManager themeManager = new ThemeManager();
                themeManager.installSavedTheme();
                dialogRef[0] = new ParticipantEventsDialog(
                        null, participant, participants, events, registrations, themeManager);
            });
            ParticipantEventsDialog dialog = dialogRef[0];
            try {
                waitForRows(dialog, 2);
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        JTable table = field(dialog, "table", JTable.class);
                        JLabel total = field(dialog, "totalCount", JLabel.class);
                        JLabel registeredCount = field(dialog, "registeredCount", JLabel.class);
                        JLabel waitingCount = field(dialog, "waitlistedCount", JLabel.class);
                        JTextField search = field(dialog, "searchField", JTextField.class);
                        TableRowSorter<?> sorter = field(dialog, "sorter", TableRowSorter.class);

                        require(total.getText().equals("2"),
                                "active registration summary count is incorrect");
                        require(registeredCount.getText().equals("1"),
                                "registered event count is incorrect");
                        require(waitingCount.getText().equals("1"),
                                "waitlisted event count is incorrect");
                        require(table.getValueAt(0, 0).toString().startsWith("Participant Events"),
                                "registrations were not initially shown in chronological order");
                        search.setText("Waitlist");
                        sorter.setRowFilter(javax.swing.RowFilter.regexFilter(
                                "(?i)" + java.util.regex.Pattern.quote("Waitlist"), 0));
                        require(table.getRowCount() == 1,
                                "event-name search did not filter registrations");
                        require(table.getValueAt(0, 0).toString().startsWith("Waitlist History"),
                                "search returned the wrong event");
                        search.setText("");
                        sorter.setRowFilter(null);
                    } catch (Exception exception) {
                        throw new RuntimeException(exception);
                    }
                });

                require(registrations.findById(waitlistEntry.id()).orElseThrow().status()
                                == RegistrationStatus.WAITLISTED,
                        "waitlisted event status was not shown in registration data");
                RegistrationOperationResult cancellation = registrations.cancel(waitlistEntry.id());
                require(cancellation.successful(), "waitlisted registration cancellation failed");
                waitForCancelledCount(dialog, 1);
                SwingUtilities.invokeAndWait(() -> {
                    try {
                        JLabel cancelledCount = field(dialog, "cancelledCount", JLabel.class);
                        JLabel activeCount = field(dialog, "totalCount", JLabel.class);
                        require(cancelledCount.getText().equals("1"),
                                "cancelled registration history was not included");
                        require(activeCount.getText().equals("1"),
                                "cancelled registration was counted as active");
                    } catch (Exception exception) {
                        throw new RuntimeException(exception);
                    }
                });

                require(registrations.findById(seated.id()).orElseThrow().status()
                                == RegistrationStatus.REGISTERED,
                        "registered event status changed unexpectedly");
                require(registrations.findById(waitlistEntry.id()).orElseThrow().status()
                                == RegistrationStatus.CANCELLED,
                        "cancelled registration history was not retained");
            } finally {
                SwingUtilities.invokeAndWait(dialog::dispose);
            }
        } finally {
            if (databaseCreated) {
                dropDatabase(baseConfig, databaseName);
            }
        }
    }

    private static Event createEvent(
            EventService service, int categoryId, String name, int capacity) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime start = LocalDateTime.now().plusDays(4).withNano(0);
        Event draft = new Event(null, name + " " + suffix, null, categoryId, null,
                start, start.plusHours(2), "Participant Events " + suffix, capacity,
                false, false, null, null, null);
        EventOperationResult result = service.create(draft, false);
        require(result.outcome() == EventOperationResult.Outcome.SUCCESS,
                "test event creation failed: " + result.message());
        return result.event();
    }

    private static Participant createParticipant(ParticipantService service) {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String phone = "055" + String.format("%07d", PHONE_COUNTER.incrementAndGet());
        Participant draft = new Participant(null, "Event", "Participant",
                suffix + "@example.com", phone, null, null, null, false, null, null);
        ParticipantOperationResult result = service.create(draft);
        require(result.successful(), "test participant creation failed: " + result.errors());
        return result.participant();
    }

    private static Registration register(
            RegistrationService service, Event event, Participant participant) {
        RegistrationOperationResult result = service.register(event.id(), participant.id());
        require(result.successful(), "test registration failed: " + result.message());
        return result.registration();
    }

    private static void waitForRows(ParticipantEventsDialog dialog, int expectedRows) throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            int[] rowCount = new int[1];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    JTable table = field(dialog, "table", JTable.class);
                    rowCount[0] = table.getRowCount();
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });
            if (rowCount[0] == expectedRows) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("Participant event registrations did not load.");
    }

    private static void waitForCancelledCount(
            ParticipantEventsDialog dialog, int expectedCount) throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            String[] count = new String[1];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    JLabel label = field(dialog, "cancelledCount", JLabel.class);
                    count[0] = label.getText();
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });
            if (Integer.toString(expectedCount).equals(count[0])) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("DataChangeBus did not refresh the cancellation history.");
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
