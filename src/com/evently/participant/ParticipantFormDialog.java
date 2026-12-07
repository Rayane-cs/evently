package com.evently.participant;

import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import com.evently.core.ui.ToastManager.ToastType;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantDataException;
import com.evently.participant.service.ParticipantOperationResult;
import com.evently.participant.service.ParticipantService;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Reusable create/edit dialog for participant records. */
public final class ParticipantFormDialog extends JDialog {
    public enum Mode {
        CREATE,
        EDIT
    }

    private static final Logger LOGGER = Logger.getLogger(ParticipantFormDialog.class.getName());

    private final Mode mode;
    private final Participant existing;
    private final ParticipantService participantService;
    private final ThemeManager themeManager;
    private final Consumer<Theme> themeListener = this::applyTheme;

    private final JTextField firstNameField = new JTextField();
    private final JTextField lastNameField = new JTextField();
    private final JTextField emailField = new JTextField();
    private final JTextField phoneField = new JTextField();
    private final JTextField roleField = new JTextField();
    private final JTextField companyField = new JTextField();
    private final JTextArea notesArea = new JTextArea(4, 32);

    private final JLabel firstNameError = errorLabel();
    private final JLabel lastNameError = errorLabel();
    private final JLabel emailError = errorLabel();
    private final JLabel phoneError = errorLabel();
    private final JLabel roleError = errorLabel();
    private final JLabel companyError = errorLabel();
    private final JLabel notesError = errorLabel();
    private final JLabel formError = errorLabel();

    private final JPanel formPanel = new JPanel(new GridBagLayout());
    private final JButton cancelButton = new JButton("Cancel");
    private final JButton saveButton;
    private boolean saving;
    private boolean themeListenerRegistered;

    public ParticipantFormDialog(
            Window owner,
            ParticipantService participantService,
            ThemeManager themeManager,
            Mode mode,
            Participant existing) {
        super(owner,
                mode == Mode.CREATE ? "New Participant" : "Edit Participant",
                ModalityType.APPLICATION_MODAL);
        this.participantService = participantService;
        this.themeManager = themeManager;
        this.mode = mode;
        this.existing = existing;
        saveButton = new JButton(mode == Mode.CREATE ? "Create Participant" : "Save Changes");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(560, 600));
        setSize(680, 720);
        setLocationRelativeTo(owner);
        setResizable(true);

        buildForm();
        if (mode == Mode.EDIT) {
            populateExisting();
        }
        installValidationClearing();
        installKeyBindings();
        themeManager.addThemeChangeListener(themeListener);
        themeListenerRegistered = true;
        applyTheme(themeManager.getCurrentTheme());
    }

    private void buildForm() {
        formPanel.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        formPanel.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridx = 0;
        constraints.gridy = 0;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        constraints.insets = new Insets(0, 0, 12, 0);

        addField(constraints, "First name *", firstNameField, firstNameError);
        addField(constraints, "Last name *", lastNameField, lastNameError);
        addField(constraints, "E-mail *", emailField, emailError);
        addField(constraints, "Phone *", phoneField, phoneError);
        addField(constraints, "Role", roleField, roleError);
        addField(constraints, "Company", companyField, companyError);

        JPanel notesPanel = new JPanel(new BorderLayout(0, 6));
        notesPanel.setOpaque(false);
        notesPanel.add(new JLabel("Notes"), BorderLayout.NORTH);
        notesArea.setLineWrap(true);
        notesArea.setWrapStyleWord(true);
        JScrollPane notesScroll = new JScrollPane(notesArea);
        notesScroll.setPreferredSize(new Dimension(400, 110));
        notesPanel.add(notesScroll, BorderLayout.CENTER);
        notesPanel.add(notesError, BorderLayout.SOUTH);
        formPanel.add(notesPanel, constraints);
        constraints.gridy++;
        formPanel.add(formError, constraints);

        JScrollPane formScroll = new JScrollPane(formPanel);
        formScroll.setBorder(null);
        formScroll.getVerticalScrollBar().setUnitIncrement(16);

        cancelButton.addActionListener(event -> dispose());
        saveButton.putClientProperty("JButton.buttonType", "roundRect");
        saveButton.addActionListener(event -> save());
        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.add(cancelButton);
        buttons.add(saveButton);
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBorder(BorderFactory.createEmptyBorder(12, 24, 16, 24));
        footer.add(buttons, BorderLayout.EAST);

        setLayout(new BorderLayout());
        add(formScroll, BorderLayout.CENTER);
        add(footer, BorderLayout.SOUTH);
    }

    private void addField(GridBagConstraints constraints, String labelText,
                          JComponent field, JLabel error) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        panel.add(new JLabel(labelText), BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        panel.add(error, BorderLayout.SOUTH);
        formPanel.add(panel, constraints);
        constraints.gridy++;
    }

    private void populateExisting() {
        if (existing == null || existing.archived()) {
            showError(formError, "This participant is no longer active.");
            saveButton.setEnabled(false);
            return;
        }
        firstNameField.setText(existing.firstName());
        lastNameField.setText(existing.lastName());
        emailField.setText(existing.email());
        phoneField.setText(existing.phone());
        roleField.setText(existing.role() == null ? "" : existing.role());
        companyField.setText(existing.company() == null ? "" : existing.company());
        notesArea.setText(existing.notes() == null ? "" : existing.notes());
    }

    private void installValidationClearing() {
        addClearingListener(firstNameField, firstNameError);
        addClearingListener(lastNameField, lastNameError);
        addClearingListener(emailField, emailError);
        addClearingListener(phoneField, phoneError);
        addClearingListener(roleField, roleError);
        addClearingListener(companyField, companyError);
        addClearingListener(notesArea, notesError);
    }

    private void addClearingListener(JTextField field, JLabel error) {
        field.getDocument().addDocumentListener(new ClearingListener(error));
    }

    private void addClearingListener(JTextArea field, JLabel error) {
        field.getDocument().addDocumentListener(new ClearingListener(error));
    }

    private void installKeyBindings() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_S, KeyEvent.CTRL_DOWN_MASK),
                "saveParticipant");
        getRootPane().getActionMap().put("saveParticipant", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                save();
            }
        });
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                "cancelParticipant");
        getRootPane().getActionMap().put("cancelParticipant", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dispose();
            }
        });
    }

    private void save() {
        if (saving || participantService == null) {
            return;
        }
        clearErrors();
        Participant draft = buildDraft();
        setSaving(true);
        new SwingWorker<ParticipantOperationResult, Void>() {
            @Override
            protected ParticipantOperationResult doInBackground() {
                return mode == Mode.CREATE
                        ? participantService.create(draft)
                        : participantService.update(draft);
            }

            @Override
            protected void done() {
                setSaving(false);
                try {
                    ParticipantOperationResult result = get();
                    if (!result.successful()) {
                        applyErrors(result.errors());
                        return;
                    }
                    ToastManager.show(
                            ParticipantFormDialog.this,
                            ToastType.SUCCESS,
                            mode == Mode.CREATE
                                    ? "Participant created successfully."
                                    : "Participant updated successfully.");
                    dispose();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    LOGGER.log(Level.SEVERE, "Participant save was interrupted.", exception);
                    showSaveError("Could not save the participant.");
                } catch (java.util.concurrent.ExecutionException exception) {
                    Throwable cause = exception.getCause() == null
                            ? exception
                            : exception.getCause();
                    LOGGER.log(Level.SEVERE, "Unable to save participant.", cause);
                    showSaveError(cause instanceof ParticipantDataException
                            ? cause.getMessage()
                            : "Could not save the participant.");
                }
            }
        }.execute();
    }

    private Participant buildDraft() {
        return new Participant(
                mode == Mode.EDIT && existing != null ? existing.id() : null,
                firstNameField.getText(),
                lastNameField.getText(),
                emailField.getText(),
                phoneField.getText(),
                roleField.getText(),
                companyField.getText(),
                notesArea.getText(),
                false,
                mode == Mode.EDIT && existing != null ? existing.createdAt() : null,
                mode == Mode.EDIT && existing != null ? existing.updatedAt() : null);
    }

    private void applyErrors(Map<String, String> errors) {
        Map<String, JLabel> fieldErrors = new LinkedHashMap<>();
        fieldErrors.put("firstName", firstNameError);
        fieldErrors.put("lastName", lastNameError);
        fieldErrors.put("email", emailError);
        fieldErrors.put("phone", phoneError);
        fieldErrors.put("role", roleError);
        fieldErrors.put("company", companyError);
        fieldErrors.put("notes", notesError);
        for (Map.Entry<String, String> entry : errors.entrySet()) {
            JLabel label = fieldErrors.get(entry.getKey());
            showError(label == null ? formError : label, entry.getValue());
        }
    }

    private void setSaving(boolean saving) {
        this.saving = saving;
        saveButton.setEnabled(!saving && !(mode == Mode.EDIT
                && (existing == null || existing.archived())));
        cancelButton.setEnabled(!saving);
        firstNameField.setEnabled(!saving);
        lastNameField.setEnabled(!saving);
        emailField.setEnabled(!saving);
        phoneField.setEnabled(!saving);
        roleField.setEnabled(!saving);
        companyField.setEnabled(!saving);
        notesArea.setEnabled(!saving);
    }

    private void clearErrors() {
        for (JLabel label : new JLabel[]{
                firstNameError, lastNameError, emailError, phoneError,
                roleError, companyError, notesError, formError}) {
            label.setText(" ");
            label.setVisible(false);
        }
    }

    private void showSaveError(String message) {
        ToastManager.show(this, ToastType.ERROR, message);
    }

    private static JLabel errorLabel() {
        JLabel label = new JLabel(" ");
        label.setVisible(false);
        label.setFont(UIManager.getFont(ThemeManager.METADATA_FONT_KEY));
        return label;
    }

    private static void showError(JLabel label, String message) {
        label.setText(message);
        label.setVisible(true);
        label.revalidate();
        label.repaint();
    }

    private void applyTheme(Theme theme) {
        setBackground(theme.surface());
        formPanel.setBackground(theme.surface());
        for (JLabel label : new JLabel[]{
                firstNameError, lastNameError, emailError, phoneError,
                roleError, companyError, notesError, formError}) {
            label.setForeground(theme.error());
        }
    }

    @Override
    public void dispose() {
        if (themeListenerRegistered) {
            themeManager.removeThemeChangeListener(themeListener);
            themeListenerRegistered = false;
        }
        super.dispose();
    }

    private final class ClearingListener implements DocumentListener {
        private final JLabel error;

        private ClearingListener(JLabel error) {
            this.error = error;
        }

        @Override
        public void insertUpdate(DocumentEvent event) {
            clear();
        }

        @Override
        public void removeUpdate(DocumentEvent event) {
            clear();
        }

        @Override
        public void changedUpdate(DocumentEvent event) {
            clear();
        }

        private void clear() {
            error.setText(" ");
            error.setVisible(false);
            formError.setText(" ");
            formError.setVisible(false);
        }
    }
}
