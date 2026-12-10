package com.evently.event;

import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.DateTimeComboPicker;
import com.evently.event.model.Event;
import com.evently.event.service.EventService;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.Optional;

/** Disposable create/edit dialog integration check. */
public final class EventFormDialogCheck {
    private EventFormDialogCheck() {
    }

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();
        Database database = new Database(config);
        database.initialize();
        com.evently.auth.TestAuth.signIn(database);
        EventService service = new EventService(database);

        final EventFormDialog[] createRef = new EventFormDialog[1];
        SwingUtilities.invokeAndWait(() -> {
            ThemeManager themeManager = new ThemeManager();
            themeManager.installSavedTheme();
            createRef[0] = new EventFormDialog(
                    null, service, themeManager,
                    EventFormDialog.Mode.CREATE, null);
        });

        EventFormDialog create = createRef[0];
        try {
            final JLabel[] nameError = new JLabel[1];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    JTextField name = field(create, "nameField", JTextField.class);
                    JTextField location = field(create, "locationField", JTextField.class);
                    name.setText("");
                    location.setText("");
                    Method save = EventFormDialog.class.getDeclaredMethod("save");
                    save.setAccessible(true);
                    save.invoke(create);
                    nameError[0] = field(create, "nameError", JLabel.class);
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });
            require(nameError[0].isVisible(), "empty name validation was not displayed");

            String uniqueName = "Form Check " + System.currentTimeMillis();
            SwingUtilities.invokeAndWait(() -> {
                try {
                    JTextField name = field(create, "nameField", JTextField.class);
                    JTextField location = field(create, "locationField", JTextField.class);
                    JTextArea description = field(create, "descriptionArea", JTextArea.class);
                    JComboBox<?> categories = field(create, "categoryField", JComboBox.class);
                    JSpinner participants = field(create, "participantsField", JSpinner.class);
                    DateTimeComboPicker start = field(create, "startPicker", DateTimeComboPicker.class);
                    DateTimeComboPicker end = field(create, "endPicker", DateTimeComboPicker.class);

                    name.setText(uniqueName);
                    location.setText("Form Test Room");
                    description.setText("Disposable EventFormDialog verification.");
                    if (categories.getItemCount() > 1) {
                        categories.setSelectedIndex(1);
                    }
                    participants.setValue(20);
                    LocalDateTime startValue = LocalDateTime.now().plusDays(5)
                            .withSecond(0).withNano(0).withMinute(0);
                    start.setDateTime(startValue);
                    end.setDateTime(startValue.plusHours(2));

                    Method save = EventFormDialog.class.getDeclaredMethod("save");
                    save.setAccessible(true);
                    save.invoke(create);
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });

            Event created = waitForEvent(service, uniqueName);

            final EventFormDialog[] editRef = new EventFormDialog[1];
            SwingUtilities.invokeAndWait(() -> {
                try {
                    ThemeManager themeManager = new ThemeManager();
                    themeManager.installSavedTheme();
                    editRef[0] = new EventFormDialog(
                            null, service, themeManager,
                            EventFormDialog.Mode.EDIT, created);
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });
            EventFormDialog edit = editRef[0];
            String updatedName = uniqueName + " Updated";
            SwingUtilities.invokeAndWait(() -> {
                try {
                    JTextField name = field(edit, "nameField", JTextField.class);
                    require(name.getText().equals(uniqueName),
                            "edit mode did not populate the existing name");
                    name.setText(updatedName);
                    Method save = EventFormDialog.class.getDeclaredMethod("save");
                    save.setAccessible(true);
                    save.invoke(edit);
                } catch (Exception exception) {
                    throw new RuntimeException(exception);
                }
            });

            waitForEvent(service, updatedName);
            edit.dispose();
            for (Event event : service.search("Form Check", null, null)) {
                if (event.name().equals(uniqueName)
                        || event.name().equals(updatedName)) {
                    service.archive(event.id());
                }
            }
            System.out.println("EventFormDialogCheck passed");
            System.exit(0);
        } finally {
            create.dispose();
        }
    }

    private static Event waitForEvent(EventService service, String name) throws Exception {
        long deadline = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < deadline) {
            Optional<Event> found = service.search(name, null, null).stream()
                    .filter(event -> event.name().equals(name))
                    .findFirst();
            if (found.isPresent()) {
                return found.get();
            }
            Thread.sleep(100);
        }
        throw new AssertionError("Event did not appear after dialog save: " + name);
    }

    private static <T> T field(Object owner, String name, Class<T> type) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
