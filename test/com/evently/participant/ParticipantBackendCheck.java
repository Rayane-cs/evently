package com.evently.participant;

import com.evently.core.DataChangeBus;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.ThemeManager;
import com.evently.participant.dao.ParticipantDao;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantOperationResult;
import com.evently.participant.service.ParticipantService;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.RowSorter;
import javax.swing.SortOrder;
import java.awt.event.ActionEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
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

        require(service.archive(participantB.id()), "second participant archive failed");
        assertNotifications(notifications, 6);
        verifyManagementUi(service);
    }

    private static void verifyManagementUi(ParticipantService service) throws Exception {
        ThemeManager themeManager = new ThemeManager();
        SwingUtilities.invokeAndWait(themeManager::installSavedTheme);
        ParticipantsPanel[] panelRef = new ParticipantsPanel[1];
        SwingUtilities.invokeAndWait(() -> {
            ParticipantsPanel panel = new ParticipantsPanel(themeManager, service);
            panelRef[0] = panel;
            Action addAction = new AbstractAction("Add Participant") {
                @Override
                public void actionPerformed(ActionEvent event) {
                    panel.openCreateDialog();
                }
            };
            Action refreshAction = new AbstractAction("Refresh") {
                @Override
                public void actionPerformed(ActionEvent event) {
                    panel.refreshData();
                }
            };
            panel.setNewParticipantAction(addAction);
            panel.setRefreshAction(refreshAction);
            panel.refreshData();
        });
        ParticipantsPanel panel = panelRef[0];
        waitForPanel(panel, 0, "No participants have been added yet.");
        require(getField(panel, "countLabel", JLabel.class).getText().equals("0 active"),
                "empty-screen participant count was incorrect");

        String suffix = UUID.randomUUID().toString().replace("-", "");
        String email = "ui-" + suffix + "@example.com";
        ParticipantFormDialog[] dialogRef = new ParticipantFormDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            dialogRef[0] = new ParticipantFormDialog(
                    null, service, themeManager, ParticipantFormDialog.Mode.CREATE, null);
            try {
                getField(dialogRef[0], "firstNameField", JTextField.class).setText("Zoe");
                getField(dialogRef[0], "emailField", JTextField.class).setText(email);
                getField(dialogRef[0], "phoneField", JTextField.class).setText("0672345678");
                invokeSave(dialogRef[0]);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        waitForFieldError(dialogRef[0], "lastNameError");
        require(getField(dialogRef[0], "firstNameField", JTextField.class).getText().equals("Zoe"),
                "form values were lost after validation failure");

        SwingUtilities.invokeAndWait(() -> {
            try {
                getField(dialogRef[0], "lastNameField", JTextField.class).setText("Participant");
                getField(dialogRef[0], "companyField", JTextField.class).setText("Example Org");
                invokeSave(dialogRef[0]);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        Participant created = waitForParticipant(service, email);
        require(created.firstName().equals("Zoe"), "create dialog did not save its fields");

        ParticipantFormDialog[] duplicateRef = new ParticipantFormDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            duplicateRef[0] = new ParticipantFormDialog(
                    null, service, themeManager, ParticipantFormDialog.Mode.CREATE, null);
            try {
                getField(duplicateRef[0], "firstNameField", JTextField.class).setText("Duplicate");
                getField(duplicateRef[0], "lastNameField", JTextField.class).setText("Person");
                getField(duplicateRef[0], "emailField", JTextField.class).setText(email);
                getField(duplicateRef[0], "phoneField", JTextField.class).setText("0672345679");
                invokeSave(duplicateRef[0]);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        waitForFieldError(duplicateRef[0], "emailError");
        require(service.searchByEmail(email).size() == 1,
                "duplicate form inserted a participant despite its field error");
        SwingUtilities.invokeAndWait(duplicateRef[0]::dispose);

        ParticipantFormDialog[] editRef = new ParticipantFormDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            editRef[0] = new ParticipantFormDialog(
                    null, service, themeManager, ParticipantFormDialog.Mode.EDIT, created);
            try {
                require(getField(editRef[0], "firstNameField", JTextField.class)
                                .getText().equals("Zoe"),
                        "edit dialog did not populate participant data");
                getField(editRef[0], "roleField", JTextField.class).setText("Speaker");
                invokeSave(editRef[0]);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        Participant updated = waitForParticipantRole(service, email, "Speaker");
        require(updated.id().equals(created.id()), "edit dialog did not preserve the participant ID");

        String cancelledEmail = "cancel-" + suffix + "@example.com";
        SwingUtilities.invokeAndWait(() -> {
            ParticipantFormDialog cancelled = new ParticipantFormDialog(
                    null, service, themeManager, ParticipantFormDialog.Mode.CREATE, null);
            try {
                getField(cancelled, "firstNameField", JTextField.class).setText("Cancelled");
                getField(cancelled, "emailField", JTextField.class).setText(cancelledEmail);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
            cancelled.dispose();
        });
        require(service.searchByEmail(cancelledEmail).isEmpty(),
                "canceling the create dialog inserted a participant");

        SwingUtilities.invokeAndWait(panel::refreshData);
        waitForPanel(panel, 1, null);
        JTextField search = getField(panel, "searchField", JTextField.class);
        SwingUtilities.invokeAndWait(() -> search.setText("Zoe"));
        waitForPanelQuery(panel, 1, null);
        SwingUtilities.invokeAndWait(() -> search.setText("no-such-participant"));
        waitForPanelQuery(panel, 0, "No participants match your search.");
        SwingUtilities.invokeAndWait(() -> search.setText(""));
        waitForPanelQuery(panel, 1, null);

        invokePanelMethod(panel, "activate");
        invokePanelMethod(panel, "activate");
        ParticipantOperationResult secondResult = service.create(participant(
                null, "Aaron", "Sorted", "sorted-" + suffix + "@example.com",
                "0772345678", null, null, null));
        require(secondResult.successful(), "could not add participant for table sorting check");
        waitForPanel(panel, 2, null);

        JTable table = getField(panel, "table", JTable.class);
        SwingUtilities.invokeAndWait(() -> {
            table.getRowSorter().setSortKeys(List.of(
                    new RowSorter.SortKey(0, SortOrder.ASCENDING)));
            table.setRowSelectionInterval(0, 0);
        });
        Optional<?> selected = (Optional<?>) invokePanelMethod(panel, "selectedParticipant");
        require(selected.isPresent()
                        && ((Participant) selected.get()).id().equals(secondResult.participant().id()),
                "sorted selection did not convert the view row to its model row");

        invokePanelMethod(panel, "deactivate");
        ParticipantOperationResult thirdResult = service.create(participant(
                null, "Mina", "Bus", "bus-" + suffix + "@example.com",
                "0782345678", null, null, null));
        require(thirdResult.successful(), "could not create participant for bus refresh check");
        Thread.sleep(400);
        require(tableRowCount(panel) == 2,
                "hidden participant panel refreshed after unregistering from DataChangeBus");
        invokePanelMethod(panel, "activate");
        waitForPanel(panel, 3, null);
        invokePanelMethod(panel, "deactivate");
        SwingUtilities.invokeAndWait(panel::removeNotify);
    }

    private static Participant waitForParticipant(ParticipantService service, String email)
            throws Exception {
        long deadline = System.currentTimeMillis() + 30000;
        while (System.currentTimeMillis() < deadline) {
            Optional<Participant> found = service.searchByEmail(email).stream().findFirst();
            if (found.isPresent()) {
                return found.get();
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Participant was not saved: " + email);
    }

    private static Participant waitForParticipantRole(
            ParticipantService service, String email, String expectedRole) throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            Optional<Participant> found = service.searchByEmail(email).stream()
                    .filter(participant -> expectedRole.equals(participant.role()))
                    .findFirst();
            if (found.isPresent()) {
                return found.get();
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Participant update was not saved: " + email);
    }

    private static void waitForPanel(ParticipantsPanel panel, int expectedRows, String state)
            throws Exception {
        long deadline = System.currentTimeMillis() + 30000;
        int observedRows = -1;
        String observedState = "";
        while (System.currentTimeMillis() < deadline) {
            flushDataChangeBus();
            Object[] observed = new Object[2];
            SwingUtilities.invokeAndWait(() -> {
                observed[0] = ((ParticipantTableModel) getFieldUnchecked(panel, "tableModel"))
                        .getRowCount();
                observed[1] = ((JLabel) getFieldUnchecked(panel, "stateLabel")).getText();
            });
            observedRows = (int) observed[0];
            observedState = (String) observed[1];
            if (observedRows == expectedRows && (state == null || observedState.equals(state))) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Participant panel did not reach expected state: expected "
                + expectedRows + " rows/" + state + ", got " + observedRows + " rows/" + observedState);
    }

    private static void waitForPanelQuery(ParticipantsPanel panel, int expectedRows, String expectedState)
            throws Exception {
        Thread.sleep(350);
        waitForPanel(panel, expectedRows, expectedState);
    }

    private static void waitForFieldError(ParticipantFormDialog dialog, String fieldName)
            throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            if (getField(dialog, fieldName, JLabel.class).isVisible()) {
                return;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Participant form did not show " + fieldName);
    }

    private static int tableRowCount(ParticipantsPanel panel) throws Exception {
        int[] rows = new int[1];
        SwingUtilities.invokeAndWait(() ->
                rows[0] = ((ParticipantTableModel) getFieldUnchecked(panel, "tableModel"))
                        .getRowCount());
        return rows[0];
    }

    private static Object invokePanelMethod(ParticipantsPanel panel, String methodName)
            throws Exception {
        Object[] result = new Object[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                Method method = ParticipantsPanel.class.getDeclaredMethod(methodName);
                method.setAccessible(true);
                result[0] = method.invoke(panel);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        });
        return result[0];
    }

    private static void invokeSave(ParticipantFormDialog dialog) throws Exception {
        Method save = ParticipantFormDialog.class.getDeclaredMethod("save");
        save.setAccessible(true);
        save.invoke(dialog);
    }

    private static <T> T getField(Object owner, String name, Class<T> type) throws Exception {
        return type.cast(getFieldUnchecked(owner, name));
    }

    private static Object getFieldUnchecked(Object owner, String name) {
        try {
            Field field = owner.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return field.get(owner);
        } catch (Exception exception) {
            throw new RuntimeException(exception);
        }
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
