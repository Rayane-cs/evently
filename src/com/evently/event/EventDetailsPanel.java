package com.evently.event;

import com.evently.core.DataChangeBus;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import com.evently.core.ui.ToastManager.ToastType;
import com.evently.event.model.Event;
import com.evently.event.model.EventStatus;
import com.evently.event.service.EventService;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantService;
import com.evently.registration.model.Registration;
import com.evently.registration.model.RegistrationStatus;
import com.evently.registration.service.RegistrationOperationResult;
import com.evently.registration.service.RegistrationService;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Event information, registrations, and waitlist actions for the Events screen. */
public final class EventDetailsPanel extends JPanel {
    private static final Logger LOGGER = Logger.getLogger(EventDetailsPanel.class.getName());
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("EEE, MMM d, yyyy  HH:mm");

    private final ThemeManager themeManager;
    private final EventService eventService;
    private final ParticipantService participantService;
    private final RegistrationService registrationService;
    private final AtomicInteger loadSequence = new AtomicInteger();
    private final Consumer<Theme> themeListener = this::applyTheme;
    private final DataChangeBus.ChangeListener dataListener = this::onDataChanged;
    private final JLabel eventName = new JLabel();
    private final JLabel eventStatus = new JLabel();
    private final JLabel category = new JLabel();
    private final JLabel dateTime = new JLabel();
    private final JLabel location = new JLabel();
    private final JTextArea description = new JTextArea();
    private final JProgressBar capacity = new JProgressBar();
    private final JLabel registeredCount = new JLabel("0");
    private final JLabel waitlistedCount = new JLabel("0");
    private final JLabel stateMessage = new JLabel();
    private final JPanel headerPanel = new JPanel(new BorderLayout(8, 0));
    private final JPanel statePanel = new JPanel(new GridLayout(0, 1, 0, 10));
    private final JPanel contentPanel = new JPanel();
    private final RegistrationTableModel registeredModel = new RegistrationTableModel();
    private final RegistrationTableModel waitlistedModel = new RegistrationTableModel();
    private final RegistrationTableModel cancelledModel = new RegistrationTableModel();
    private final JTable registeredTable = createRegistrationTable(registeredModel);
    private final JTable waitlistedTable = createRegistrationTable(waitlistedModel);
    private final JTable cancelledTable = createRegistrationTable(cancelledModel);
    private final JLabel registeredEmpty = new JLabel("No registered participants.");
    private final JLabel waitlistedEmpty = new JLabel("No one is on the waitlist.");
    private final JLabel cancelledEmpty = new JLabel("No cancelled registrations.");
    private JScrollPane contentScroll;
    private final JButton addParticipantButton = new JButton("Add Participant");
    private final JButton editEventButton = new JButton("Edit");
    private final JButton archiveEventButton = new JButton("Archive");
    private final JButton retryButton = new JButton("Retry");
    private final Runnable closeAction;
    private Consumer<Event> editAction = event -> { };
    private Consumer<Event> archiveAction = event -> { };
    private Integer eventId;
    private Event currentEvent;
    private boolean operationRunning;

    public EventDetailsPanel(
            ThemeManager themeManager,
            EventService eventService,
            ParticipantService participantService,
            RegistrationService registrationService,
            Runnable closeAction) {
        super(new BorderLayout());
        this.themeManager = themeManager;
        this.eventService = eventService;
        this.participantService = participantService;
        this.registrationService = registrationService;
        this.closeAction = closeAction;

        setMinimumSize(new Dimension(0, 0));
        setPreferredSize(new Dimension(400, 0));
        buildPanel();
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeDetails");
        getActionMap().put("closeDetails", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                closeAction.run();
            }
        });
        themeManager.addThemeChangeListener(themeListener);
        DataChangeBus.register(dataListener);
        applyTheme(themeManager.getCurrentTheme());
    }

    public void setActions(Consumer<Event> editAction, Consumer<Event> archiveAction) {
        this.editAction = editAction == null ? event -> { } : editAction;
        this.archiveAction = archiveAction == null ? event -> { } : archiveAction;
    }

    public void showEvent(int selectedEventId) {
        eventId = selectedEventId;
        refreshData();
    }

    public void clearEvent() {
        eventId = null;
        currentEvent = null;
        loadSequence.incrementAndGet();
        eventName.setText("");
        registeredModel.setRows(List.of());
        waitlistedModel.setRows(List.of());
        cancelledModel.setRows(List.of());
        showState("Select an event to view its details.", false);
    }

    Event getCurrentEvent() {
        return currentEvent;
    }

    public void refreshData() {
        if (eventId == null) {
            return;
        }
        if (eventService == null || participantService == null || registrationService == null) {
            showState("Event details are unavailable.", true);
            return;
        }

        int requestedEventId = eventId;
        int sequence = loadSequence.incrementAndGet();
        showState("Loading event details...", false);
        new SwingWorker<DetailsData, Void>() {
            @Override
            protected DetailsData doInBackground() {
                Optional<Event> foundEvent = eventService.findById(requestedEventId);
                if (foundEvent.isEmpty()) {
                    return null;
                }

                List<RegistrationDetails> registered = new ArrayList<>();
                List<RegistrationDetails> waitlisted = new ArrayList<>();
                List<RegistrationDetails> cancelled = new ArrayList<>();
                for (Registration registration : registrationService.listByEvent(requestedEventId)) {
                    Participant participant = participantService
                            .findByIdIncludingArchived(registration.participantId())
                            .orElse(null);
                    RegistrationDetails details = new RegistrationDetails(registration, participant);
                    if (registration.status() == RegistrationStatus.WAITLISTED) {
                        waitlisted.add(details);
                    } else if (registration.status() == RegistrationStatus.CANCELLED) {
                        cancelled.add(details);
                    } else {
                        registered.add(details);
                    }
                }
                return new DetailsData(foundEvent.get(), registered, waitlisted, cancelled);
            }

            @Override
            protected void done() {
                if (sequence != loadSequence.get()
                        || !Integer.valueOf(requestedEventId).equals(eventId)) {
                    return;
                }
                try {
                    DetailsData result = get();
                    if (result == null) {
                        showState("This event is no longer available.", true);
                        closeAction.run();
                        return;
                    }
                    showDetails(result);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showLoadError(exception);
                } catch (ExecutionException exception) {
                    showLoadError(exception.getCause() == null ? exception : exception.getCause());
                }
            }
        }.execute();
    }

    public void dispose() {
        loadSequence.incrementAndGet();
        DataChangeBus.unregister(dataListener);
        themeManager.removeThemeChangeListener(themeListener);
    }

    private void buildPanel() {
        headerPanel.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 10));
        JLabel heading = new JLabel("Event details");
        heading.setFont(UIManager.getFont("Evently.sectionTitleFont"));
        JButton closeButton = new JButton("Close");
        closeButton.addActionListener(event -> closeAction.run());
        headerPanel.add(heading, BorderLayout.WEST);
        headerPanel.add(closeButton, BorderLayout.EAST);

        JPanel eventHeader = new JPanel(new BorderLayout(0, 8));
        eventHeader.setOpaque(false);
        eventName.setFont(UIManager.getFont("Evently.pageTitleFont"));
        eventName.setVerticalAlignment(JLabel.TOP);
        eventStatus.setOpaque(true);
        eventStatus.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        JPanel statusActions = new JPanel(new BorderLayout(8, 0));
        statusActions.setOpaque(false);
        statusActions.add(eventStatus, BorderLayout.WEST);
        JPanel eventActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        eventActions.setOpaque(false);
        editEventButton.addActionListener(event -> {
            if (currentEvent != null) {
                editAction.accept(currentEvent);
            }
        });
        archiveEventButton.addActionListener(event -> {
            if (currentEvent != null) {
                archiveAction.accept(currentEvent);
            }
        });
        eventActions.add(editEventButton);
        eventActions.add(archiveEventButton);
        statusActions.add(eventActions, BorderLayout.EAST);
        eventHeader.add(eventName, BorderLayout.NORTH);
        eventHeader.add(statusActions, BorderLayout.CENTER);

        JPanel eventInfo = new JPanel(new GridLayout(0, 1, 0, 7));
        eventInfo.setOpaque(false);
        eventInfo.add(category);
        eventInfo.add(dateTime);
        eventInfo.add(location);
        description.setEditable(false);
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        description.setOpaque(false);
        description.setFocusable(false);
        description.setRows(3);

        capacity.setStringPainted(true);
        capacity.setBorderPainted(false);
        JPanel capacitySection = new JPanel(new BorderLayout(0, 6));
        capacitySection.setOpaque(false);
        JLabel capacityHeading = new JLabel("Capacity");
        capacityHeading.setFont(UIManager.getFont("Evently.sectionTitleFont"));
        capacitySection.add(capacityHeading, BorderLayout.NORTH);
        capacitySection.add(capacity, BorderLayout.CENTER);

        JPanel registrationHeading = new JPanel(new BorderLayout());
        registrationHeading.setOpaque(false);
        JLabel participantsLabel = new JLabel("Participants");
        participantsLabel.setFont(UIManager.getFont("Evently.sectionTitleFont"));
        addParticipantButton.addActionListener(event -> loadParticipantChoices());
        registrationHeading.add(participantsLabel, BorderLayout.WEST);
        registrationHeading.add(addParticipantButton, BorderLayout.EAST);

        JPanel registeredSection = createTableSection(
                "Registered", registeredCount, registeredTable, registeredEmpty);
        JPanel waitlistedSection = createTableSection(
                "Waitlist", waitlistedCount, waitlistedTable, waitlistedEmpty);
        JPanel cancelledSection = createTableSection(
                "Cancelled", new JLabel(""), cancelledTable, cancelledEmpty);

        contentPanel.setLayout(new javax.swing.BoxLayout(contentPanel, javax.swing.BoxLayout.Y_AXIS));
        contentPanel.setBorder(BorderFactory.createEmptyBorder(14, 14, 18, 14));
        contentPanel.add(eventHeader);
        contentPanel.add(Box.createVerticalStrut(16));
        contentPanel.add(eventInfo);
        contentPanel.add(description);
        contentPanel.add(Box.createVerticalStrut(16));
        contentPanel.add(capacitySection);
        contentPanel.add(Box.createVerticalStrut(18));
        contentPanel.add(registrationHeading);
        contentPanel.add(Box.createVerticalStrut(8));
        contentPanel.add(registeredSection);
        contentPanel.add(Box.createVerticalStrut(10));
        contentPanel.add(waitlistedSection);
        contentPanel.add(Box.createVerticalStrut(10));
        contentPanel.add(cancelledSection);

        contentScroll = new JScrollPane(contentPanel);
        contentScroll.setBorder(null);
        contentScroll.getVerticalScrollBar().setUnitIncrement(16);

        stateMessage.setHorizontalAlignment(JLabel.CENTER);
        statePanel.setBorder(BorderFactory.createEmptyBorder(18, 16, 18, 16));
        retryButton.addActionListener(event -> refreshData());
        statePanel.add(stateMessage);
        statePanel.add(retryButton);

        showState("Select an event to view its details.", false);
    }

    private JPanel createTableSection(
            String title, JLabel count, JTable table, JLabel emptyMessage) {
        JPanel section = new JPanel(new BorderLayout(0, 6));
        section.setOpaque(false);
        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        JLabel titleLabel = new JLabel(title);
        titleLabel.setFont(UIManager.getFont("Evently.bodyFont"));
        heading.add(titleLabel, BorderLayout.WEST);
        heading.add(count, BorderLayout.EAST);

        JScrollPane scroll = new JScrollPane(table);
        scroll.setPreferredSize(new Dimension(350, 124));
        scroll.setBorder(BorderFactory.createLineBorder(UIManager.getColor("Evently.border")));
        emptyMessage.setHorizontalAlignment(JLabel.CENTER);
        emptyMessage.setFont(UIManager.getFont("Evently.metadataFont"));
        section.add(heading, BorderLayout.NORTH);
        section.add(scroll, BorderLayout.CENTER);
        section.add(emptyMessage, BorderLayout.SOUTH);
        return section;
    }

    private JTable createRegistrationTable(RegistrationTableModel model) {
        JTable table = new JTable(model);
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(32);
        table.setFillsViewportHeight(true);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                showRegistrationMenu(event, table, model);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showRegistrationMenu(event, table, model);
            }
        });
        return table;
    }

    private void showRegistrationMenu(
            MouseEvent event, JTable table, RegistrationTableModel model) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int viewRow = table.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            return;
        }
        table.setRowSelectionInterval(viewRow, viewRow);
        int modelRow = table.convertRowIndexToModel(viewRow);
        RegistrationDetails selected = model.getRow(modelRow);

        JPopupMenu menu = new JPopupMenu();
        JMenuItem attended = new JMenuItem("Mark attended");
        attended.setEnabled(!operationRunning && currentEvent != null
                && !currentEvent.cancelled() && !currentEvent.archived()
                && selected.registration().status().occupiesSeat());
        attended.addActionListener(action ->
                updateAttendance(selected.registration(), RegistrationStatus.ATTENDED));
        JMenuItem absent = new JMenuItem("Mark absent");
        absent.setEnabled(!operationRunning && currentEvent != null
                && !currentEvent.cancelled() && !currentEvent.archived()
                && selected.registration().status().occupiesSeat());
        absent.addActionListener(action -> updateAttendance(
                selected.registration(), RegistrationStatus.ABSENT));
        JMenuItem remove = new JMenuItem("Cancel registration");
        remove.setEnabled(!operationRunning && currentEvent != null
                && !currentEvent.cancelled() && !currentEvent.archived()
                && selected.registration().status() != RegistrationStatus.CANCELLED);
        remove.addActionListener(action -> confirmRemoval(selected));
        menu.add(attended);
        menu.add(absent);
        menu.addSeparator();
        menu.add(remove);
        menu.show(event.getComponent(), event.getX(), event.getY());
    }

    private void showDetails(DetailsData details) {
        currentEvent = details.event();
        eventName.setText(currentEvent.name());
        category.setText("Category  |  " + currentEvent.categoryName());
        dateTime.setText(DATE_TIME_FORMAT.format(currentEvent.startDateTime())
                + " - " + DATE_TIME_FORMAT.format(currentEvent.endDateTime()));
        location.setText(currentEvent.location());
        description.setText(currentEvent.description() == null || currentEvent.description().isBlank()
                ? "No description."
                : currentEvent.description());
        long occupied = details.registered().stream()
                .filter(row -> row.registration().status().occupiesSeat())
                .count();
        int max = currentEvent.maxParticipants();
        capacity.setMaximum(max);
        capacity.setValue((int) Math.min(max, occupied));
        capacity.setString(occupied + " / " + max + " seats  |  "
                + Math.max(0, max - occupied) + " remaining");
        registeredModel.setRows(details.registered());
        waitlistedModel.setRows(details.waitlisted());
        cancelledModel.setRows(details.cancelled());
        registeredCount.setText(Integer.toString(details.registered().size()));
        waitlistedCount.setText(Integer.toString(details.waitlisted().size()));
        registeredEmpty.setVisible(details.registered().isEmpty());
        waitlistedEmpty.setVisible(details.waitlisted().isEmpty());
        cancelledEmpty.setVisible(details.cancelled().isEmpty());
        editEventButton.setEnabled(!currentEvent.archived());
        archiveEventButton.setEnabled(!currentEvent.archived());
        addParticipantButton.setEnabled(!currentEvent.cancelled()
                && !currentEvent.archived() && !operationRunning);
        eventStatus.setText(currentEvent.getStatus().name());
        eventStatus.setBackground(statusColor(currentEvent.getStatus(), themeManager.getCurrentTheme()));
        showContent();
    }

    private void showContent() {
        removeAll();
        add(headerPanel, BorderLayout.NORTH);
        add(contentScroll, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private void showState(String message, boolean error) {
        stateMessage.setText(message);
        retryButton.setVisible(error);
        removeAll();
        add(headerPanel, BorderLayout.NORTH);
        add(statePanel, BorderLayout.CENTER);
        statePanel.setVisible(true);
        revalidate();
        repaint();
    }

    private void showLoadError(Throwable failure) {
        LOGGER.log(Level.SEVERE, "Unable to load event details.", failure);
        showState("Could not load event details. Try again.", true);
        ToastManager.show(SwingUtilities.getWindowAncestor(this),
                ToastType.ERROR, "Could not load event details.");
    }

    private void onDataChanged(DataChangeBus.ChangeType type) {
        if (eventId == null) {
            return;
        }
        if (type == DataChangeBus.ChangeType.EVENT_UPDATED
                || type == DataChangeBus.ChangeType.EVENT_ARCHIVED
                || type == DataChangeBus.ChangeType.REGISTRATION_CHANGED
                || type == DataChangeBus.ChangeType.PARTICIPANT_UPDATED
                || type == DataChangeBus.ChangeType.PARTICIPANT_ARCHIVED) {
            refreshData();
        }
    }

    private void loadParticipantChoices() {
        if (operationRunning || currentEvent == null || participantService == null) {
            return;
        }
        int requestedEventId = currentEvent.id();
        addParticipantButton.setEnabled(false);
        new SwingWorker<List<Participant>, Void>() {
            @Override
            protected List<Participant> doInBackground() {
                return participantService.listActiveParticipants();
            }

            @Override
            protected void done() {
                if (currentEvent == null || eventId == null || requestedEventId != eventId) {
                    return;
                }
                addParticipantButton.setEnabled(!currentEvent.cancelled());
                try {
                    List<Participant> participants = get();
                    if (participants.isEmpty()) {
                        ToastManager.show(SwingUtilities.getWindowAncestor(EventDetailsPanel.this),
                                ToastType.INFO, "There are no active participants to add.");
                        return;
                    }
                    Participant selected = chooseParticipant(participants);
                    if (selected != null) {
                        runRegistration(requestedEventId, selected.id(), false);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showLoadError(exception);
                } catch (ExecutionException exception) {
                    showLoadError(exception.getCause() == null ? exception : exception.getCause());
                }
            }
        }.execute();
    }

    private Participant chooseParticipant(List<Participant> participants) {
        JComboBox<ParticipantChoice> choices = new JComboBox<>();
        for (Participant participant : participants) {
            choices.addItem(new ParticipantChoice(participant));
        }
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.add(new JLabel("Choose an active participant to add."), BorderLayout.NORTH);
        content.add(choices, BorderLayout.CENTER);

        Window owner = SwingUtilities.getWindowAncestor(this);
        JDialog dialog = new JDialog(owner, "Add participant", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setLayout(new BorderLayout(0, 10));
        dialog.add(content, BorderLayout.CENTER);
        JButton cancel = new JButton("Cancel");
        JButton add = new JButton("Add");
        final Participant[] selected = new Participant[1];
        cancel.addActionListener(event -> dialog.dispose());
        add.addActionListener(event -> {
            ParticipantChoice choice = (ParticipantChoice) choices.getSelectedItem();
            if (choice != null) {
                selected[0] = choice.participant();
            }
            dialog.dispose();
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.add(cancel);
        buttons.add(add);
        dialog.add(buttons, BorderLayout.SOUTH);
        dialog.getRootPane().setDefaultButton(add);
        dialog.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelPicker");
        dialog.getRootPane().getActionMap().put("cancelPicker", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dialog.dispose();
            }
        });
        dialog.setSize(400, 160);
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return selected[0];
    }

    private void runRegistration(int requestedEventId, int participantId, boolean allowWaitlist) {
        if (operationRunning || !Integer.valueOf(requestedEventId).equals(eventId)
                || registrationService == null) {
            return;
        }
        setOperationRunning(true);
        new SwingWorker<RegistrationOperationResult, Void>() {
            @Override
            protected RegistrationOperationResult doInBackground() {
                return registrationService.register(requestedEventId, participantId, allowWaitlist);
            }

            @Override
            protected void done() {
                setOperationRunning(false);
                try {
                    RegistrationOperationResult result = get();
                    if (result.requiresWaitlistConfirmation()) {
                        int choice = JOptionPane.showConfirmDialog(
                                SwingUtilities.getWindowAncestor(EventDetailsPanel.this),
                                result.message(),
                                "Event is full",
                                JOptionPane.YES_NO_OPTION,
                                JOptionPane.WARNING_MESSAGE);
                        if (choice == JOptionPane.YES_OPTION) {
                            runRegistration(requestedEventId, participantId, true);
                        }
                        return;
                    }
                    if (!result.successful()) {
                        showOperationError(result.message());
                        return;
                    }
                    String message = result.registration().status() == RegistrationStatus.WAITLISTED
                            ? "Participant added to the waitlist."
                            : "Participant added to the event.";
                    ToastManager.show(SwingUtilities.getWindowAncestor(EventDetailsPanel.this),
                            ToastType.SUCCESS, message);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showOperationFailure(exception);
                } catch (ExecutionException exception) {
                    showOperationFailure(exception.getCause() == null ? exception : exception.getCause());
                }
            }
        }.execute();
    }

    private void updateAttendance(Registration registration, RegistrationStatus status) {
        if (registrationService == null) {
            return;
        }
        runRegistrationOperation(
                () -> registrationService.markAttendance(registration.id(), status),
                status == RegistrationStatus.ATTENDED
                        ? "Attendance marked."
                        : "Participant marked absent.");
    }

    private void confirmRemoval(RegistrationDetails details) {
        String participantName = details.displayName();
        String cancellationNote = details.registration().status().occupiesSeat()
                ? "\nIf a seat opens, the earliest waitlisted participant will be promoted."
                : "\nThe participant will remain in the waitlist history.";
        int choice = JOptionPane.showConfirmDialog(
                SwingUtilities.getWindowAncestor(this),
                "Cancel " + participantName + "'s registration for this event?"
                        + cancellationNote
                        + "\nThe cancellation will remain in the registration history.",
                "Cancel registration",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (choice == JOptionPane.YES_OPTION && registrationService != null) {
            runRegistrationOperation(
                    () -> registrationService.cancel(details.registration().id()),
                    "Registration removed. The waitlist has been updated.");
        }
    }

    private void runRegistrationOperation(
            RegistrationOperation operation, String successMessage) {
        if (operationRunning) {
            return;
        }
        setOperationRunning(true);
        new SwingWorker<RegistrationOperationResult, Void>() {
            @Override
            protected RegistrationOperationResult doInBackground() {
                return operation.execute();
            }

            @Override
            protected void done() {
                setOperationRunning(false);
                try {
                    RegistrationOperationResult result = get();
                    if (!result.successful()) {
                        showOperationError(result.message());
                        return;
                    }
                    ToastManager.show(SwingUtilities.getWindowAncestor(EventDetailsPanel.this),
                            ToastType.SUCCESS,
                            result.message() == null ? successMessage : result.message());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showOperationFailure(exception);
                } catch (ExecutionException exception) {
                    showOperationFailure(exception.getCause() == null ? exception : exception.getCause());
                }
            }
        }.execute();
    }

    private void setOperationRunning(boolean running) {
        operationRunning = running;
        if (currentEvent != null) {
            addParticipantButton.setEnabled(!running
                    && !currentEvent.cancelled() && !currentEvent.archived());
        }
        registeredTable.setEnabled(!running);
        waitlistedTable.setEnabled(!running);
    }

    private void showOperationError(String message) {
        ToastManager.show(SwingUtilities.getWindowAncestor(this),
                ToastType.WARNING, message == null ? "The registration could not be changed." : message);
    }

    private void showOperationFailure(Throwable failure) {
        LOGGER.log(Level.SEVERE, "Unable to update event registrations.", failure);
        ToastManager.show(SwingUtilities.getWindowAncestor(this),
                ToastType.ERROR, "Could not update event registrations.");
    }

    private void applyTheme(Theme theme) {
        setBackground(theme.surface());
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, theme.border()));
        statePanel.setBackground(theme.surface());
        stateMessage.setForeground(theme.secondaryText());
        contentPanel.setBackground(theme.surface());
        for (JLabel label : List.of(eventName, category, dateTime, location,
                registeredCount, waitlistedCount, registeredEmpty, waitlistedEmpty, cancelledEmpty)) {
            label.setForeground(theme.primaryText());
        }
        eventStatus.setForeground(theme.buttonForeground());
        if (currentEvent != null) {
            eventStatus.setBackground(statusColor(currentEvent.getStatus(), theme));
        }
        description.setForeground(theme.secondaryText());
        capacity.setForeground(theme.primary());
        capacity.setBackground(theme.secondarySurface());
        for (JTable table : List.of(registeredTable, waitlistedTable, cancelledTable)) {
            table.setBackground(theme.surface());
            table.setForeground(theme.primaryText());
            table.setSelectionBackground(theme.selectedBackground());
            table.setSelectionForeground(theme.primaryText());
            table.setGridColor(theme.divider());
            table.getTableHeader().setBackground(theme.surface());
            table.getTableHeader().setForeground(theme.primaryText());
        }
    }

    private static java.awt.Color statusColor(EventStatus status, Theme theme) {
        return switch (status) {
            case UPCOMING -> theme.primary();
            case ONGOING -> theme.success();
            case COMPLETED -> theme.mutedText();
            case CANCELLED -> theme.error();
        };
    }

    private record DetailsData(
            Event event,
            List<RegistrationDetails> registered,
            List<RegistrationDetails> waitlisted,
            List<RegistrationDetails> cancelled) {
    }

    private record RegistrationDetails(Registration registration, Participant participant) {
        String displayName() {
            if (participant == null) {
                return "Participant #" + registration.participantId();
            }
            return participant.firstName() + " " + participant.lastName()
                    + (participant.archived() ? " (Archived)" : "");
        }
    }

    private record ParticipantChoice(Participant participant) {
        @Override
        public String toString() {
            return participant.firstName() + " " + participant.lastName()
                    + "  |  " + participant.email();
        }
    }

    @FunctionalInterface
    private interface RegistrationOperation {
        RegistrationOperationResult execute();
    }

    private static final class RegistrationTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Participant", "Email", "Status"};
        private List<RegistrationDetails> rows = List.of();

        void setRows(List<RegistrationDetails> rows) {
            this.rows = List.copyOf(rows);
            fireTableDataChanged();
        }

        RegistrationDetails getRow(int row) {
            return rows.get(row);
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            RegistrationDetails row = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> row.displayName();
                case 1 -> row.participant() == null ? "" : row.participant().email();
                case 2 -> row.registration().status().name();
                default -> null;
            };
        }
    }

}
