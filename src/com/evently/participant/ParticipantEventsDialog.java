package com.evently.participant;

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
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Registration history and management for one participant. */
public final class ParticipantEventsDialog extends JDialog {
    private static final Logger LOGGER = Logger.getLogger(ParticipantEventsDialog.class.getName());
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MMM d, yyyy  HH:mm");

    private final ParticipantService participantService;
    private final EventService eventService;
    private final RegistrationService registrationService;
    private final ThemeManager themeManager;
    private final RegistrationTableModel tableModel = new RegistrationTableModel();
    private final JTable table = new JTable(tableModel);
    private final TableRowSorter<RegistrationTableModel> sorter = new TableRowSorter<>(tableModel);
    private final JTextField searchField = new JTextField();
    private final JLabel participantName = new JLabel();
    private final JLabel description = new JLabel("Manage this participant's event registrations.");
    private final JLabel totalCount = new JLabel("0");
    private final JLabel registeredCount = new JLabel("0");
    private final JLabel waitlistedCount = new JLabel("0");
    private final JLabel cancelledCount = new JLabel("0");
    private final JLabel stateLabel = new JLabel("Loading registrations...");
    private final JButton addButton = new JButton("Add to Event");
    private final JButton cancelButton = new JButton("Cancel Registration");
    private final JButton refreshButton = new JButton("Refresh");
    private final Timer searchTimer;
    private final AtomicInteger loadSequence = new AtomicInteger();
    private final DataChangeBus.ChangeListener dataListener = this::onDataChanged;
    private final java.util.function.Consumer<Theme> themeListener = this::applyTheme;
    private final int participantId;
    private Participant currentParticipant;
    private SwingWorker<ParticipantEventData, Void> loadWorker;
    private boolean operationRunning;
    private boolean disposed;

    public ParticipantEventsDialog(
            Window owner,
            Participant participant,
            ParticipantService participantService,
            EventService eventService,
            RegistrationService registrationService,
            ThemeManager themeManager) {
        super(owner, "Participant Events", ModalityType.APPLICATION_MODAL);
        this.participantId = Objects.requireNonNull(participant, "participant").id();
        this.participantService = Objects.requireNonNull(participantService, "participantService");
        this.eventService = Objects.requireNonNull(eventService, "eventService");
        this.registrationService = Objects.requireNonNull(registrationService, "registrationService");
        this.themeManager = Objects.requireNonNull(themeManager, "themeManager");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setLayout(new BorderLayout(0, 12));
        setMinimumSize(new Dimension(760, 480));
        setSize(980, 650);
        setLocationRelativeTo(owner);
        buildUi();

        searchTimer = new Timer(250, event -> applySearch());
        searchTimer.setRepeats(false);
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                searchTimer.restart();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                searchTimer.restart();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                searchTimer.restart();
            }
        });

        bindShortcuts();
        themeManager.addThemeChangeListener(themeListener);
        DataChangeBus.register(dataListener);
        applyTheme(themeManager.getCurrentTheme());
        refreshData();
    }

    @Override
    public void dispose() {
        if (!disposed) {
            disposed = true;
            searchTimer.stop();
            loadSequence.incrementAndGet();
            if (loadWorker != null && !loadWorker.isDone()) {
                loadWorker.cancel(true);
            }
            DataChangeBus.unregister(dataListener);
            themeManager.removeThemeChangeListener(themeListener);
        }
        super.dispose();
    }

    public void refreshData() {
        if (disposed) {
            return;
        }
        int sequence = loadSequence.incrementAndGet();
        if (loadWorker != null && !loadWorker.isDone()) {
            loadWorker.cancel(true);
        }
        stateLabel.setText("Loading registrations...");
        loadWorker = new SwingWorker<>() {
            @Override
            protected ParticipantEventData doInBackground() {
                Participant participant = participantService.findByIdIncludingArchived(participantId)
                        .orElse(null);
                List<RegistrationRow> rows = new ArrayList<>();
                List<Registration> registrations = registrationService.listByParticipant(participantId);
                for (Registration registration : registrations) {
                    Event event = eventService.findByIdIncludingArchived(registration.eventId())
                            .orElse(null);
                    rows.add(new RegistrationRow(registration, event));
                }
                rows.sort(Comparator
                        .comparing((RegistrationRow row) -> row.event() == null
                                ? null : row.event().startDateTime(),
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(row -> row.registration().registeredAt()));
                return new ParticipantEventData(participant, rows);
            }

            @Override
            protected void done() {
                if (disposed || sequence != loadSequence.get()) {
                    return;
                }
                loadWorker = null;
                try {
                    ParticipantEventData data = get();
                    if (data.participant() == null) {
                        currentParticipant = null;
                        tableModel.setRows(List.of());
                        updateSummary(List.of());
                        stateLabel.setText("This participant no longer exists.");
                        addButton.setEnabled(false);
                        cancelButton.setEnabled(false);
                        return;
                    }
                    currentParticipant = data.participant();
                    participantName.setText(currentParticipant.firstName()
                            + " " + currentParticipant.lastName());
                    tableModel.setRows(data.rows());
                    updateSummary(data.rows());
                    applySearch();
                    if (data.rows().isEmpty()) {
                        stateLabel.setText("This participant has no event registrations yet.");
                    } else if (table.getRowCount() == 0) {
                        stateLabel.setText("No events match your search.");
                    } else {
                        stateLabel.setText(data.participant().archived()
                                ? "This participant is archived. Registration changes are disabled."
                                : "Registrations are shown in event date order.");
                    }
                    addButton.setEnabled(!currentParticipant.archived() && !operationRunning);
                    updateActions();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showLoadError(exception);
                } catch (ExecutionException exception) {
                    showLoadError(exception.getCause() == null ? exception : exception.getCause());
                }
            }
        };
        loadWorker.execute();
    }

    private void buildUi() {
        JPanel header = new JPanel(new BorderLayout(12, 0));
        header.setBorder(BorderFactory.createEmptyBorder(18, 20, 0, 20));
        JPanel titles = new JPanel(new GridLayout(2, 1, 0, 3));
        titles.setOpaque(false);
        participantName.setFont(UIManager.getFont(ThemeManager.PAGE_TITLE_FONT_KEY));
        description.setFont(UIManager.getFont(ThemeManager.SECONDARY_FONT_KEY));
        titles.add(participantName);
        titles.add(description);
        header.add(titles, BorderLayout.CENTER);
        JButton close = new JButton("Close");
        close.addActionListener(event -> dispose());
        header.add(close, BorderLayout.EAST);

        JPanel summary = new JPanel(new GridLayout(1, 4, 10, 0));
        summary.setBorder(BorderFactory.createEmptyBorder(0, 20, 0, 20));
        summary.add(summaryCard("Active registrations", totalCount));
        summary.add(summaryCard("Registered", registeredCount));
        summary.add(summaryCard("Waitlisted", waitlistedCount));
        summary.add(summaryCard("Cancelled history", cancelledCount));

        searchField.setPreferredSize(new Dimension(260, 36));
        searchField.putClientProperty("JTextField.placeholderText", "Search event name");
        JButton clearSearch = new JButton("Clear");
        clearSearch.addActionListener(event -> searchField.setText(""));
        refreshButton.addActionListener(event -> refreshData());
        addButton.putClientProperty("JButton.buttonType", "roundRect");
        addButton.addActionListener(event -> loadAvailableEvents());
        cancelButton.addActionListener(event -> cancelSelected());
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        toolbar.setBorder(BorderFactory.createEmptyBorder(0, 20, 0, 20));
        toolbar.add(new JLabel("Search"));
        toolbar.add(searchField);
        toolbar.add(clearSearch);
        toolbar.add(refreshButton);
        toolbar.add(addButton);
        toolbar.add(cancelButton);

        table.setRowSorter(sorter);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(36);
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(230);
        table.getColumnModel().getColumn(1).setPreferredWidth(140);
        table.getColumnModel().getColumn(2).setPreferredWidth(160);
        table.getColumnModel().getColumn(3).setPreferredWidth(180);
        table.getColumnModel().getColumn(4).setPreferredWidth(130);
        table.getColumnModel().getColumn(5).setPreferredWidth(120);
        table.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                setText(value instanceof LocalDateTime dateTime
                        ? DATE_FORMAT.format(dateTime)
                        : "—");
            }
        });
        table.getColumnModel().getColumn(4).setCellRenderer(new StatusRenderer());
        table.getColumnModel().getColumn(5).setCellRenderer(new StatusRenderer());
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateActions();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                showContextMenu(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showContextMenu(event);
            }

        });
        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createEmptyBorder(0, 20, 0, 20));
        stateLabel.setBorder(BorderFactory.createEmptyBorder(6, 20, 6, 20));
        stateLabel.setFont(UIManager.getFont(ThemeManager.METADATA_FONT_KEY));

        JPanel content = new JPanel(new BorderLayout(0, 8));
        JPanel controls = new JPanel(new BorderLayout(0, 8));
        controls.setOpaque(false);
        controls.add(summary, BorderLayout.NORTH);
        controls.add(toolbar, BorderLayout.SOUTH);
        content.add(controls, BorderLayout.NORTH);
        content.add(tableScroll, BorderLayout.CENTER);
        add(header, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
        add(stateLabel, BorderLayout.SOUTH);
    }

    private JPanel summaryCard(String title, JLabel value) {
        JPanel card = new JPanel(new GridLayout(2, 1, 0, 5));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Evently.border")),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)));
        JLabel label = new JLabel(title);
        label.setFont(UIManager.getFont(ThemeManager.METADATA_FONT_KEY));
        value.setFont(UIManager.getFont(ThemeManager.SECTION_TITLE_FONT_KEY));
        card.add(label);
        card.add(value);
        return card;
    }

    private void updateSummary(List<RegistrationRow> rows) {
        long active = rows.stream()
                .filter(row -> row.registration().status() != RegistrationStatus.CANCELLED)
                .count();
        long registered = rows.stream()
                .filter(row -> row.registration().status().occupiesSeat())
                .count();
        long waitlisted = rows.stream()
                .filter(row -> row.registration().status() == RegistrationStatus.WAITLISTED)
                .count();
        long cancelled = rows.stream()
                .filter(row -> row.registration().status() == RegistrationStatus.CANCELLED)
                .count();
        totalCount.setText(Long.toString(active));
        registeredCount.setText(Long.toString(registered));
        waitlistedCount.setText(Long.toString(waitlisted));
        cancelledCount.setText(Long.toString(cancelled));
    }

    private void applySearch() {
        String query = searchField.getText().trim();
        sorter.setRowFilter(query.isEmpty() ? null
                : RowFilter.regexFilter("(?i)" + java.util.regex.Pattern.quote(query), 0));
        if (!tableModel.rows().isEmpty() && table.getRowCount() == 0) {
            stateLabel.setText("No events match your search.");
        } else if (!tableModel.rows().isEmpty()) {
            stateLabel.setText("Registrations are shown in event date order.");
        }
    }

    private void updateActions() {
        RegistrationRow selected = selectedRow();
        boolean canModify = selected != null && !operationRunning && currentParticipant != null
                && !currentParticipant.archived();
        addButton.setEnabled(canModify || (!operationRunning
                && currentParticipant != null && !currentParticipant.archived()));
        cancelButton.setEnabled(canModify && isCancellable(selected));
    }

    private RegistrationRow selectedRow() {
        int viewRow = table.getSelectedRow();
        return viewRow < 0 ? null : tableModel.getRow(table.convertRowIndexToModel(viewRow));
    }

    private boolean isCancellable(RegistrationRow row) {
        Event event = row.event();
        return row.registration().status() != RegistrationStatus.CANCELLED
                && event != null
                && !event.archived()
                && !event.cancelled()
                && event.getStatus() != EventStatus.COMPLETED;
    }

    private void showContextMenu(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int viewRow = table.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            table.clearSelection();
        } else {
            table.setRowSelectionInterval(viewRow, viewRow);
        }
        RegistrationRow selected = selectedRow();
        JPopupMenu menu = new JPopupMenu();
        JMenuItem markAttended = new JMenuItem("Mark attended");
        markAttended.setEnabled(selected != null && selected.registration().status().occupiesSeat()
                && !operationRunning && currentParticipant != null && !currentParticipant.archived());
        markAttended.addActionListener(action -> updateAttendance(RegistrationStatus.ATTENDED));
        JMenuItem markAbsent = new JMenuItem("Mark absent");
        markAbsent.setEnabled(selected != null && selected.registration().status().occupiesSeat()
                && !operationRunning && currentParticipant != null && !currentParticipant.archived());
        markAbsent.addActionListener(action -> updateAttendance(RegistrationStatus.ABSENT));
        JMenuItem cancel = new JMenuItem("Cancel registration");
        cancel.setEnabled(selected != null && isCancellable(selected) && !operationRunning
                && currentParticipant != null && !currentParticipant.archived());
        cancel.addActionListener(action -> cancelSelected());
        menu.add(markAttended);
        menu.add(markAbsent);
        menu.addSeparator();
        menu.add(cancel);
        menu.show(event.getComponent(), event.getX(), event.getY());
    }

    private void loadAvailableEvents() {
        if (operationRunning || currentParticipant == null || currentParticipant.archived()) {
            return;
        }
        setOperationRunning(true);
        new SwingWorker<List<EventCandidate>, Void>() {
            @Override
            protected List<EventCandidate> doInBackground() {
                Set<Integer> registeredEventIds = new HashSet<>();
                for (Registration registration : registrationService.listByParticipant(participantId)) {
                    if (registration.status() != RegistrationStatus.CANCELLED) {
                        registeredEventIds.add(registration.eventId());
                    }
                }
                List<EventCandidate> candidates = new ArrayList<>();
                for (Event event : eventService.search(null, null, null)) {
                    if (event.archived() || event.cancelled()
                            || event.getStatus() == EventStatus.COMPLETED
                            || registeredEventIds.contains(event.id())) {
                        continue;
                    }
                    candidates.add(new EventCandidate(
                            event, registrationService.countOccupied(event.id())));
                }
                return candidates;
            }

            @Override
            protected void done() {
                setOperationRunning(false);
                try {
                    List<EventCandidate> candidates = get();
                    if (candidates.isEmpty()) {
                        ToastManager.show(ParticipantEventsDialog.this, ToastType.INFO,
                                "There are no eligible events to add.");
                        return;
                    }
                    EventCandidate selected = chooseEvent(candidates);
                    if (selected != null) {
                        confirmAndRegister(selected);
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showOperationFailure(exception, "Could not load eligible events.");
                } catch (ExecutionException exception) {
                    showOperationFailure(exception.getCause() == null ? exception : exception.getCause(),
                            "Could not load eligible events.");
                }
            }
        }.execute();
    }

    private EventCandidate chooseEvent(List<EventCandidate> candidates) {
        EventSelectionDialog dialog = new EventSelectionDialog(this, candidates, themeManager);
        dialog.setVisible(true);
        return dialog.selectedCandidate();
    }

    private void confirmAndRegister(EventCandidate candidate) {
        Event event = candidate.event();
        String seats = candidate.remaining() > 0
                ? candidate.remaining() + " seat(s) available"
                : "Full; joining requires waitlist confirmation";
        String message = event.name() + "\n"
                + event.categoryName() + " | " + DATE_FORMAT.format(event.startDateTime()) + "\n"
                + event.location() + " | " + seats + "\n\nRegister this participant?";
        int choice = JOptionPane.showConfirmDialog(this, message, "Confirm registration",
                JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice == JOptionPane.YES_OPTION) {
            register(candidate.event().id(), false);
        }
    }

    private void register(int eventId, boolean allowWaitlist) {
        if (operationRunning || currentParticipant == null || currentParticipant.archived()) {
            return;
        }
        setOperationRunning(true);
        new SwingWorker<RegistrationOperationResult, Void>() {
            @Override
            protected RegistrationOperationResult doInBackground() {
                return registrationService.register(eventId, participantId, allowWaitlist);
            }

            @Override
            protected void done() {
                setOperationRunning(false);
                try {
                    RegistrationOperationResult result = get();
                    if (result.requiresWaitlistConfirmation()) {
                        int choice = JOptionPane.showConfirmDialog(
                                ParticipantEventsDialog.this,
                                result.message(),
                                "Event is full",
                                JOptionPane.YES_NO_OPTION,
                                JOptionPane.WARNING_MESSAGE);
                        if (choice == JOptionPane.YES_OPTION) {
                            register(eventId, true);
                        }
                    } else if (result.successful()) {
                        ToastManager.show(ParticipantEventsDialog.this, ToastType.SUCCESS,
                                result.registration().status() == RegistrationStatus.WAITLISTED
                                        ? "Participant joined the waitlist."
                                        : "Participant registered for the event.");
                    } else {
                        ToastManager.show(ParticipantEventsDialog.this, ToastType.WARNING,
                                result.message());
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showOperationFailure(exception, "Could not register the participant.");
                } catch (ExecutionException exception) {
                    showOperationFailure(exception.getCause() == null ? exception : exception.getCause(),
                            "Could not register the participant.");
                }
            }
        }.execute();
    }

    private void cancelSelected() {
        RegistrationRow selected = selectedRow();
        if (selected == null || operationRunning || !isCancellable(selected)) {
            return;
        }
        String eventName = selected.event().name();
        String warning = selected.registration().status().occupiesSeat()
                ? "\nCancelling this seat may promote the earliest waitlisted participant."
                : "\nThis participant will be removed from the waitlist.";
        int choice = JOptionPane.showConfirmDialog(this,
                "Cancel the registration for \"" + eventName + "\"?" + warning
                        + "\nThe cancellation will remain in the participant's history.",
                "Cancel Registration",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        runRegistrationOperation(
                () -> registrationService.cancel(selected.registration().id()),
                "Registration cancelled.");
    }

    private void updateAttendance(RegistrationStatus status) {
        RegistrationRow selected = selectedRow();
        if (selected == null || operationRunning
                || !selected.registration().status().occupiesSeat()) {
            return;
        }
        runRegistrationOperation(
                () -> registrationService.markAttendance(selected.registration().id(), status),
                status == RegistrationStatus.ATTENDED ? "Attendance marked." : "Participant marked absent.");
    }

    private void runRegistrationOperation(
            RegistrationOperation operation, String fallbackMessage) {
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
                    if (result.successful()) {
                        ToastManager.show(ParticipantEventsDialog.this, ToastType.SUCCESS,
                                result.message() == null ? fallbackMessage : result.message());
                    } else {
                        ToastManager.show(ParticipantEventsDialog.this, ToastType.WARNING,
                                result.message());
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showOperationFailure(exception, fallbackMessage);
                } catch (ExecutionException exception) {
                    showOperationFailure(exception.getCause() == null ? exception : exception.getCause(),
                            fallbackMessage);
                }
            }
        }.execute();
    }

    private void setOperationRunning(boolean running) {
        operationRunning = running;
        refreshButton.setEnabled(!running);
        addButton.setEnabled(!running && currentParticipant != null && !currentParticipant.archived());
        updateActions();
    }

    private void onDataChanged(DataChangeBus.ChangeType type) {
        if (type == DataChangeBus.ChangeType.REGISTRATION_CHANGED
                || type == DataChangeBus.ChangeType.EVENT_UPDATED
                || type == DataChangeBus.ChangeType.EVENT_ARCHIVED
                || type == DataChangeBus.ChangeType.PARTICIPANT_UPDATED
                || type == DataChangeBus.ChangeType.PARTICIPANT_ARCHIVED) {
            refreshData();
        }
    }

    private void showLoadError(Throwable failure) {
        LOGGER.log(Level.SEVERE, "Unable to load participant event registrations.", failure);
        stateLabel.setText("Could not load registrations. Try refreshing.");
        ToastManager.show(this, ToastType.ERROR, "Could not load participant events.");
    }

    private void showOperationFailure(Throwable failure, String message) {
        LOGGER.log(Level.SEVERE, "Participant event operation failed.", failure);
        ToastManager.show(this, ToastType.ERROR, message);
    }

    private void applyTheme(Theme theme) {
        getContentPane().setBackground(theme.background());
        table.setBackground(theme.surface());
        table.setForeground(theme.primaryText());
        table.setGridColor(theme.divider());
        table.setSelectionBackground(theme.selectedBackground());
        table.setSelectionForeground(theme.primaryText());
        table.getTableHeader().setBackground(theme.surface());
        table.getTableHeader().setForeground(theme.primaryText());
        stateLabel.setForeground(theme.secondaryText());
        for (JLabel label : List.of(participantName, description, totalCount, registeredCount,
                waitlistedCount, cancelledCount)) {
            label.setForeground(theme.primaryText());
        }
    }

    private void bindShortcuts() {
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK), "focusEventSearch");
        getRootPane().getActionMap().put("focusEventSearch", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                searchField.requestFocusInWindow();
                searchField.selectAll();
            }
        });
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refreshParticipantEvents");
        getRootPane().getActionMap().put("refreshParticipantEvents", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                refreshData();
            }
        });
        getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeParticipantEvents");
        getRootPane().getActionMap().put("closeParticipantEvents", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dispose();
            }
        });
    }

    @FunctionalInterface
    private interface RegistrationOperation {
        RegistrationOperationResult execute();
    }

    private record ParticipantEventData(Participant participant, List<RegistrationRow> rows) {
    }

    private record RegistrationRow(Registration registration, Event event) {
    }

    private record EventCandidate(Event event, long occupied) {
        long remaining() {
            return Math.max(0, event.maxParticipants() - occupied);
        }
    }

    private static final class RegistrationTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Event", "Category", "Starts", "Location", "Registration", "Event status"
        };
        private List<RegistrationRow> rows = List.of();

        void setRows(List<RegistrationRow> rows) {
            this.rows = List.copyOf(rows);
            fireTableDataChanged();
        }

        List<RegistrationRow> rows() {
            return rows;
        }

        RegistrationRow getRow(int modelRow) {
            return rows.get(modelRow);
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
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 2 ? LocalDateTime.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            RegistrationRow row = rows.get(rowIndex);
            Event event = row.event();
            return switch (columnIndex) {
                case 0 -> event == null ? "Event #" + row.registration().eventId()
                        : event.name() + (event.archived() ? " (Archived)" : "");
                case 1 -> event == null ? "" : event.categoryName();
                case 2 -> event == null ? null : event.startDateTime();
                case 3 -> event == null ? "" : event.location();
                case 4 -> row.registration().status().name();
                case 5 -> event == null ? "Unavailable"
                        : event.archived() ? "Archived"
                        : event.getStatus().name();
                default -> throw new IndexOutOfBoundsException("Unknown registration column: " + columnIndex);
            };
        }
    }

    private static final class StatusRenderer extends DefaultTableCellRenderer {
        @Override
        public java.awt.Component getTableCellRendererComponent(
                JTable table, Object value, boolean selected, boolean focused, int row, int column) {
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            setText(value == null ? "" : value.toString());
            setHorizontalAlignment(CENTER);
            if (!selected) {
                if (value != null && value.equals("WAITLISTED")) {
                    setBackground(UIManager.getColor("Evently.warning"));
                    setForeground(UIManager.getColor("Evently.buttonForeground"));
                } else if (value != null && value.equals("CANCELLED")) {
                    setBackground(UIManager.getColor("Evently.secondarySurface"));
                    setForeground(UIManager.getColor("Evently.mutedText"));
                } else if (value != null && value.toString().startsWith("Full")) {
                    setBackground(UIManager.getColor("Evently.error"));
                    setForeground(UIManager.getColor("Evently.buttonForeground"));
                } else {
                    setBackground(table.getBackground());
                    setForeground(table.getForeground());
                }
            }
            return this;
        }
    }

    private static final class EventSelectionDialog extends JDialog {
        private final EventCandidateTableModel model;
        private final JTable table;
        private final TableRowSorter<EventCandidateTableModel> sorter;
        private final JTextField search = new JTextField();
        private final Timer searchTimer;
        private final ThemeManager themeManager;
        private final Consumer<Theme> themeListener;
        private EventCandidate selected;

        private EventSelectionDialog(
                Window owner, List<EventCandidate> candidates, ThemeManager themeManager) {
            super(owner, "Add Participant to Event", ModalityType.APPLICATION_MODAL);
            this.themeManager = themeManager;
            model = new EventCandidateTableModel(candidates);
            table = new JTable(model);
            sorter = new TableRowSorter<>(model);
            table.setRowSorter(sorter);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.setRowHeight(34);
            table.setFillsViewportHeight(true);
            table.getColumnModel().getColumn(0).setPreferredWidth(220);
            table.getColumnModel().getColumn(1).setPreferredWidth(120);
            table.getColumnModel().getColumn(2).setPreferredWidth(150);
            table.getColumnModel().getColumn(3).setPreferredWidth(160);
            table.getColumnModel().getColumn(4).setPreferredWidth(120);
            table.getColumnModel().getColumn(2).setCellRenderer(new DefaultTableCellRenderer() {
                @Override
                protected void setValue(Object value) {
                    setText(value instanceof LocalDateTime dateTime
                            ? DATE_FORMAT.format(dateTime)
                            : "—");
                }
            });
            table.getColumnModel().getColumn(4).setCellRenderer(new StatusRenderer());
            search.putClientProperty("JTextField.placeholderText", "Search events");
            searchTimer = new Timer(250, event -> sorter.setRowFilter(
                    search.getText().isBlank() ? null : RowFilter.regexFilter(
                            "(?i)" + java.util.regex.Pattern.quote(search.getText().trim()), 0)));
            searchTimer.setRepeats(false);
            search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
                @Override
                public void insertUpdate(javax.swing.event.DocumentEvent event) {
                    searchTimer.restart();
                }

                @Override
                public void removeUpdate(javax.swing.event.DocumentEvent event) {
                    searchTimer.restart();
                }

                @Override
                public void changedUpdate(javax.swing.event.DocumentEvent event) {
                    searchTimer.restart();
                }
            });

            JPanel top = new JPanel(new BorderLayout(8, 8));
            top.setBorder(BorderFactory.createEmptyBorder(14, 14, 10, 14));
            top.add(new JLabel("Choose an eligible event. Full events require separate waitlist consent."),
                    BorderLayout.NORTH);
            top.add(search, BorderLayout.SOUTH);
            JScrollPane scroll = new JScrollPane(table);
            scroll.setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
            JButton cancel = new JButton("Cancel");
            JButton add = new JButton("Continue");
            add.addActionListener(event -> {
                int viewRow = table.getSelectedRow();
                if (viewRow >= 0) {
                    selected = model.getCandidate(table.convertRowIndexToModel(viewRow));
                    dispose();
                }
            });
            cancel.addActionListener(event -> dispose());
            table.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (event.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                        add.doClick();
                    }
                }
            });
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
            buttons.setBorder(BorderFactory.createEmptyBorder(8, 14, 12, 14));
            buttons.add(cancel);
            buttons.add(add);
            add(top, BorderLayout.NORTH);
            add(scroll, BorderLayout.CENTER);
            add(buttons, BorderLayout.SOUTH);
            getRootPane().setDefaultButton(add);
            getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                    KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeEventSelection");
            getRootPane().getActionMap().put("closeEventSelection", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    dispose();
                }
            });
            themeListener = theme -> {
                table.setBackground(theme.surface());
                table.setForeground(theme.primaryText());
                table.setSelectionBackground(theme.selectedBackground());
                table.getTableHeader().setBackground(theme.surface());
                table.getTableHeader().setForeground(theme.primaryText());
            };
            themeManager.addThemeChangeListener(themeListener);
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
            setSize(820, 480);
            setLocationRelativeTo(owner);
        }

        @Override
        public void dispose() {
            searchTimer.stop();
            themeManager.removeThemeChangeListener(themeListener);
            super.dispose();
        }

        EventCandidate selectedCandidate() {
            searchTimer.stop();
            return selected;
        }
    }

    private static final class EventCandidateTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Event", "Category", "Starts", "Location", "Seats"};
        private final List<EventCandidate> candidates;

        private EventCandidateTableModel(List<EventCandidate> candidates) {
            this.candidates = List.copyOf(candidates);
        }

        EventCandidate getCandidate(int row) {
            return candidates.get(row);
        }

        @Override
        public int getRowCount() {
            return candidates.size();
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
        public Class<?> getColumnClass(int columnIndex) {
            return columnIndex == 2 ? LocalDateTime.class : String.class;
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            EventCandidate candidate = candidates.get(rowIndex);
            Event event = candidate.event();
            return switch (columnIndex) {
                case 0 -> event.name();
                case 1 -> event.categoryName();
                case 2 -> event.startDateTime();
                case 3 -> event.location();
                case 4 -> candidate.remaining() > 0
                        ? candidate.remaining() + " available"
                        : "Full — waitlist";
                default -> throw new IndexOutOfBoundsException("Unknown event candidate column: " + columnIndex);
            };
        }
    }
}
