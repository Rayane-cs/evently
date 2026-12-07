package com.evently.event;

import com.evently.core.ui.DateTimeComboPicker;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import com.evently.core.ui.ToastManager.ToastType;
import com.evently.event.model.Category;
import com.evently.event.model.Event;
import com.evently.event.service.EventDataException;
import com.evently.event.service.EventOperationResult;
import com.evently.event.service.EventConflictResult;
import com.evently.event.service.EventService;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;

/** Reusable create/edit dialog for event records. */
public final class EventFormDialog extends JDialog {
    public enum Mode {
        CREATE,
        EDIT
    }

    private final Mode mode;
    private final Event existing;
    private final EventService eventService;
    private final ThemeManager themeManager;

    private final JTextField nameField = new JTextField();
    private final JComboBox<CategoryChoice> categoryField = new JComboBox<>();
    private final DateTimeComboPicker startPicker = new DateTimeComboPicker();
    private final DateTimeComboPicker endPicker = new DateTimeComboPicker();
    private final JTextField locationField = new JTextField();
    private final JSpinner participantsField =
            new JSpinner(new javax.swing.SpinnerNumberModel(1, 1, 100000, 1));
    private final JTextArea descriptionArea = new JTextArea(4, 30);
    private final JCheckBox cancelledField = new JCheckBox("Cancelled");

    private final JLabel nameError = errorLabel();
    private final JLabel categoryError = errorLabel();
    private final JLabel startError = errorLabel();
    private final JLabel endError = errorLabel();
    private final JLabel locationError = errorLabel();
    private final JLabel participantsError = errorLabel();

    private JButton saveButton;
    private boolean conflictConfirmed;
    private boolean saving;

    public EventFormDialog(Window owner, EventService eventService, ThemeManager themeManager,
                           Mode mode, Event existing) {
        super(owner,
                mode == Mode.CREATE ? "New Event" : "Edit Event",
                ModalityType.APPLICATION_MODAL);
        this.eventService = eventService;
        this.themeManager = themeManager;
        this.mode = mode;
        this.existing = existing;

        setMinimumSize(new Dimension(620, 560));
        setSize(720, 620);
        setLocationRelativeTo(owner);
        setResizable(true);

        buildForm();
        loadCategories();
        populateMode();
        installValidationClearing();
        installKeyBindings();
        themeManager.addThemeChangeListener(this::applyTheme);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                themeManager.removeThemeChangeListener(EventFormDialog.this::applyTheme);
            }
        });
        applyTheme(themeManager.getCurrentTheme());
    }

    private void buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.insets = new Insets(0, 0, 14, 0);

        c.gridy++;
        addField(form, c, "Event name", nameField, nameError);
        c.gridy++;

        addField(form, c, "Category", categoryField, categoryError);
        c.gridy++;

        JPanel startPanel = labeled("Start", startPicker);
        form.add(startPanel, c);
        c.gridy++;
        c.insets = new Insets(0, 0, 8, 0);
        form.add(startError, c);

        c.gridy++;
        c.insets = new Insets(4, 0, 14, 0);
        JPanel endPanel = labeled("End", endPicker);
        form.add(endPanel, c);
        c.gridy++;
        c.insets = new Insets(0, 0, 8, 0);
        form.add(endError, c);

        c.gridy++;
        c.insets = new Insets(4, 0, 14, 0);
        addField(form, c, "Location", locationField, locationError);
        c.gridy++;

        addField(form, c, "Maximum participants", participantsField, participantsError);
        c.gridy++;

        JPanel descriptionPanel = new JPanel(new BorderLayout(0, 6));
        descriptionPanel.setOpaque(false);
        JLabel descriptionLabel = new JLabel("Description");
        descriptionArea.setLineWrap(true);
        descriptionArea.setWrapStyleWord(true);
        JScrollPane descriptionScroll = new JScrollPane(descriptionArea);
        descriptionScroll.setPreferredSize(new Dimension(400, 100));
        descriptionPanel.add(descriptionLabel, BorderLayout.NORTH);
        descriptionPanel.add(descriptionScroll, BorderLayout.CENTER);
        form.add(descriptionPanel, c);
        c.gridy++;

        form.add(cancelledField, c);

        JButton cancelButton = new JButton("Cancel");
        cancelButton.addActionListener(event -> dispose());
        saveButton = new JButton(mode == Mode.CREATE ? "Create Event" : "Save Changes");
        saveButton.putClientProperty("JButton.buttonType", "roundRect");
        saveButton.addActionListener(event -> save());

        JPanel actions = new JPanel(new BorderLayout());
        actions.setBorder(BorderFactory.createEmptyBorder(12, 24, 16, 24));
        JPanel actionButtons = new JPanel();
        actionButtons.setOpaque(false);
        actionButtons.add(cancelButton);
        actionButtons.add(saveButton);
        actions.add(actionButtons, BorderLayout.EAST);

        JScrollPane scroll = new JScrollPane(form);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        setLayout(new BorderLayout());
        add(scroll, BorderLayout.CENTER);
        add(actions, BorderLayout.SOUTH);
    }

    private JPanel labeled(String title, JComponent field) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        panel.add(new JLabel(title), BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        return panel;
    }

    private void addField(JPanel form, GridBagConstraints c, String label,
                          JComponent field, JLabel error) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        panel.add(new JLabel(label), BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        form.add(panel, c);
        c.gridy++;
        c.insets = new Insets(0, 0, 8, 0);
        form.add(error, c);
        c.gridy++;
        c.insets = new Insets(4, 0, 14, 0);
    }

    private void loadCategories() {
        try {
            List<Category> categories = eventService.listCategories();
            categoryField.removeAllItems();
            categoryField.addItem(new CategoryChoice("Select category", null));
            for (Category category : categories) {
                categoryField.addItem(new CategoryChoice(category.name(), category.id()));
            }
        } catch (EventDataException exception) {
            categoryField.removeAllItems();
            JOptionPane.showMessageDialog(
                    this,
                    "Could not load event categories.",
                    "Event form error",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private void populateMode() {
        if (mode == Mode.CREATE) {
            LocalDateTime start = roundUp(LocalDateTime.now().plusHours(1));
            startPicker.setMinimum(LocalDateTime.now());
            startPicker.setDateTime(start);
            endPicker.setMinimum(start);
            endPicker.setDateTime(start.plusHours(1));
            participantsField.setValue(1);
            cancelledField.setSelected(false);
            return;
        }

        if (existing == null) {
            JOptionPane.showMessageDialog(
                    this,
                    "The selected event no longer exists.",
                    "Event unavailable",
                    JOptionPane.WARNING_MESSAGE);
            dispose();
            return;
        }
        nameField.setText(existing.name());
        locationField.setText(existing.location());
        descriptionArea.setText(existing.description() == null ? "" : existing.description());
        participantsField.setValue(existing.maxParticipants());
        cancelledField.setSelected(existing.cancelled());
        startPicker.setDateTime(existing.startDateTime());
        endPicker.setDateTime(existing.endDateTime());

        for (int i = 0; i < categoryField.getItemCount(); i++) {
            CategoryChoice choice = categoryField.getItemAt(i);
            if (choice.id() != null && choice.id() == existing.categoryId()) {
                categoryField.setSelectedIndex(i);
                break;
            }
        }
        startPicker.setMinimum(mode == Mode.EDIT ? null : LocalDateTime.now());
        endPicker.setMinimum(existing.startDateTime());
    }

    private static LocalDateTime roundUp(LocalDateTime value) {
        int minute = value.getMinute();
        int remainder = minute % 5;
        if (remainder == 0) {
            return value.withSecond(0).withNano(0);
        }
        return value.plusMinutes(5 - remainder).withSecond(0).withNano(0);
    }

    private void installValidationClearing() {
        DocumentListener listener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                conflictConfirmed = false;
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                conflictConfirmed = false;
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                conflictConfirmed = false;
            }
        };
        nameField.getDocument().addDocumentListener(listener);
        locationField.getDocument().addDocumentListener(listener);
        descriptionArea.getDocument().addDocumentListener(listener);
        nameField.getDocument().addDocumentListener(new ClearingListener(nameError, nameField));
        locationField.getDocument().addDocumentListener(new ClearingListener(locationError, locationField));
        categoryField.addActionListener(event -> {
            conflictConfirmed = false;
            clearCategoryError();
        });
        participantsField.addChangeListener(event -> {
            conflictConfirmed = false;
            clearError(participantsError);
        });
        cancelledField.addActionListener(event -> conflictConfirmed = false);
        startPicker.addChangeListener(value -> conflictConfirmed = false);
        endPicker.addChangeListener(value -> conflictConfirmed = false);
    }

    private void installKeyBindings() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_S, KeyEvent.CTRL_DOWN_MASK),
                "saveEvent");
        getRootPane().getActionMap().put("saveEvent", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                save();
            }
        });
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                "cancelEvent");
        getRootPane().getActionMap().put("cancelEvent", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dispose();
            }
        });
    }

    private void save() {
        if (saving) {
            return;
        }
        clearErrors();
        Event draft = buildDraft();
        if (!validateLocally(draft)) {
            return;
        }

        setSaving(true);
        new SwingWorker<EventOperationResult, Void>() {
            @Override
            protected EventOperationResult doInBackground() {
                if (mode == Mode.CREATE) {
                    return eventService.create(draft, conflictConfirmed);
                }
                return eventService.update(draft, conflictConfirmed);
            }

            @Override
            protected void done() {
                setSaving(false);
                try {
                    EventOperationResult result = get();
                    if (result.outcome() == EventOperationResult.Outcome.INVALID) {
                        applyServiceError(result.message());
                        return;
                    }
                    if (result.outcome() == EventOperationResult.Outcome.CONFLICT) {
                        if (askConflict()) {
                            conflictConfirmed = true;
                            save();
                        }
                        return;
                    }
                    ToastManager.show(
                            EventFormDialog.this,
                            ToastType.SUCCESS,
                            mode == Mode.CREATE
                                    ? "Event created successfully."
                                    : "Event updated successfully.");
                    dispose();
                } catch (Exception exception) {
                    Throwable cause = exception.getCause();
                    if (cause instanceof EventDataException eventDataException) {
                        JOptionPane.showMessageDialog(
                                EventFormDialog.this,
                                eventDataException.getMessage(),
                                "Could not save event",
                                JOptionPane.ERROR_MESSAGE);
                    } else {
                        JOptionPane.showMessageDialog(
                                EventFormDialog.this,
                                "Could not save the event.",
                                "Could not save event",
                                JOptionPane.ERROR_MESSAGE);
                    }
                }
            }
        }.execute();
    }

    private Event buildDraft() {
        CategoryChoice categoryChoice =
                (CategoryChoice) categoryField.getSelectedItem();
        int categoryId = categoryChoice == null || categoryChoice.id() == null
                ? -1
                : categoryChoice.id();
        Integer id = mode == Mode.EDIT && existing != null ? existing.id() : null;
        Integer createdBy = mode == Mode.EDIT && existing != null
                ? existing.createdBy()
                : null;
        boolean archived = mode == Mode.EDIT && existing != null
                && existing.archived();
        LocalDateTime createdAt = mode == Mode.EDIT && existing != null
                ? existing.createdAt()
                : null;
        LocalDateTime updatedAt = mode == Mode.EDIT && existing != null
                ? existing.updatedAt()
                : null;

        return new Event(
                id,
                nameField.getText().trim(),
                descriptionArea.getText().trim(),
                categoryId,
                categoryChoice == null ? null : categoryChoice.name(),
                startPicker.getDateTime(),
                endPicker.getDateTime(),
                locationField.getText().trim(),
                (Integer) participantsField.getValue(),
                cancelledField.isSelected(),
                archived,
                createdBy,
                createdAt,
                updatedAt);
    }

    private boolean validateLocally(Event event) {
        boolean valid = true;
        if (event.name() == null || event.name().isBlank()) {
            showError(nameError, "Event name is required.");
            valid = false;
        } else if (event.name().length() > 150) {
            showError(nameError, "Event name must not exceed 150 characters.");
            valid = false;
        }
        if (event.categoryId() < 1) {
            showError(categoryError, "A category must be selected.");
            valid = false;
        }
        if (event.location() == null || event.location().isBlank()) {
            showError(locationError, "Location is required.");
            valid = false;
        } else if (event.location().length() > 200) {
            showError(locationError, "Location must not exceed 200 characters.");
            valid = false;
        }
        if (event.startDateTime() == null) {
            showError(startError, "Start date/time is required.");
            valid = false;
        } else if (mode == Mode.CREATE && event.startDateTime().isBefore(LocalDateTime.now())) {
            showError(startError, "A new event cannot start in the past.");
            valid = false;
        }
        if (event.endDateTime() == null) {
            showError(endError, "End date/time is required.");
            valid = false;
        } else if (event.startDateTime() != null
                && !event.endDateTime().isAfter(event.startDateTime())) {
            showError(endError, "End date/time must be after start date/time.");
            valid = false;
        }
        if (event.maxParticipants() < 1) {
            showError(participantsError, "Maximum participants must be at least 1.");
            valid = false;
        }
        return valid;
    }

    private boolean askConflict() {
        int choice = JOptionPane.showOptionDialog(
                this,
                "Another event overlaps this location and time.\nSave anyway or go back and edit?",
                "Scheduling conflict",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                new String[]{"Save Anyway", "Go Back"},
                "Go Back");
        return choice == 0;
    }

    private void applyServiceError(String message) {
        if (message == null) {
            return;
        }
        String lower = message.toLowerCase();
        if (lower.contains("name")) {
            showError(nameError, message);
        } else if (lower.contains("category")) {
            showError(categoryError, message);
        } else if (lower.contains("location")) {
            showError(locationError, message);
        } else if (lower.contains("capacity") || lower.contains("participants")) {
            showError(participantsError, message);
        } else if (lower.contains("end")) {
            showError(endError, message);
        } else if (lower.contains("start")) {
            showError(startError, message);
        } else {
            JOptionPane.showMessageDialog(
                    this,
                    message,
                    "Could not save event",
                    JOptionPane.WARNING_MESSAGE);
        }
    }

    private void setSaving(boolean saving) {
        this.saving = saving;
        saveButton.setEnabled(!saving);
    }

    private void clearErrors() {
        clearError(nameError);
        clearError(categoryError);
        clearError(startError);
        clearError(endError);
        clearError(locationError);
        clearError(participantsError);
    }

    private void clearCategoryError() {
        clearError(categoryError);
    }

    private static JLabel errorLabel() {
        JLabel label = new JLabel(" ");
        label.setVisible(false);
        label.setFont(UIManager.getFont("Evently.metadataFont"));
        label.setForeground(UIManager.getColor("Evently.error"));
        return label;
    }

    private static void showError(JLabel label, String message) {
        label.setText(message);
        label.setVisible(true);
        label.revalidate();
        label.repaint();
    }

    private static void clearError(JLabel label) {
        label.setText(" ");
        label.setVisible(false);
    }

    private final class ClearingListener implements DocumentListener {
        private final JLabel error;
        private final JComponent field;

        private ClearingListener(JLabel error, JComponent field) {
            this.error = error;
            this.field = field;
        }

        @Override
        public void insertUpdate(DocumentEvent event) {
            clearField();
        }

        @Override
        public void removeUpdate(DocumentEvent event) {
            clearField();
        }

        @Override
        public void changedUpdate(DocumentEvent event) {
            clearField();
        }

        private void clearField() {
            clearError(error);
            field.setBorder(UIManager.getBorder("TextField.border"));
        }
    }

    private void applyTheme(Theme theme) {
        nameError.setForeground(theme.error());
        categoryError.setForeground(theme.error());
        startError.setForeground(theme.error());
        endError.setForeground(theme.error());
        locationError.setForeground(theme.error());
        participantsError.setForeground(theme.error());
        getContentPane().setBackground(theme.surface());
    }

    private record CategoryChoice(String name, Integer id) {
        @Override
        public String toString() {
            return name;
        }
    }
}
