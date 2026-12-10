package com.evently.participant;

import com.evently.core.DataChangeBus;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.Icons;
import com.evently.core.ui.Refreshable;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import com.evently.core.ui.ToastManager.ToastType;
import com.evently.event.service.EventService;
import com.evently.participant.model.Participant;
import com.evently.participant.service.ParticipantDataException;
import com.evently.participant.service.ParticipantService;
import com.evently.registration.service.RegistrationService;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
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
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Active-participant search and management screen. */
public final class ParticipantsPanel extends JPanel implements Refreshable {
    private static final Logger LOGGER = Logger.getLogger(ParticipantsPanel.class.getName());
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MMM d, yyyy");

    private final ThemeManager themeManager;
    private final ParticipantService participantService;
    private final EventService eventService;
    private final RegistrationService registrationService;
    private final ParticipantTableModel tableModel = new ParticipantTableModel();
    private final JTable table = new JTable(tableModel);
    private final JTextField searchField = new JTextField();
    private final JLabel countLabel = new JLabel("0 active");
    private final JLabel stateLabel = new JLabel();
    private final JButton addButton = new JButton("Add Participant");
    private final JButton clearSearchButton = new JButton("Clear");
    private final JButton refreshButton = new JButton("Refresh");
    private final JButton stateActionButton = new JButton();
    private final JButton clearStateButton = new JButton("Clear search");
    private final JButton editButton;
    private final JButton archiveButton;
    private final JButton eventsButton;
    private final JMenuItem refreshMenuItem = new JMenuItem("Refresh");
    private final JPanel statePanel = new JPanel(new GridBagLayout());
    private final JPanel displayPanel = new JPanel(new CardLayout());
    private final Timer searchTimer;
    private final AtomicLong loadSequence = new AtomicLong();
    private final Action editAction;
    private final Action archiveAction;
    private final Action eventsAction;
    private final JPopupMenu contextMenu = new JPopupMenu();
    private final DataChangeBus.ChangeListener dataListener = type -> {
        if (type == DataChangeBus.ChangeType.PARTICIPANT_CREATED
                || type == DataChangeBus.ChangeType.PARTICIPANT_UPDATED
                || type == DataChangeBus.ChangeType.PARTICIPANT_ARCHIVED) {
            refreshData();
        }
    };
    private final Consumer<Theme> themeListener = this::applyTheme;

    private Action newParticipantAction;
    private Action refreshAction;
    private SwingWorker<ParticipantLoad, Void> loadWorker;
    private boolean dataListenerRegistered;
    private boolean themeListenerRegistered;
    private boolean archiveRunning;

    public ParticipantsPanel(ThemeManager themeManager) {
        this(themeManager, resolveService());
    }

    ParticipantsPanel(ThemeManager themeManager, ParticipantService participantService) {
        this(themeManager, new ServiceSetup(participantService, null, null));
    }

    ParticipantsPanel(ThemeManager themeManager, ParticipantService participantService,
                      EventService eventService, RegistrationService registrationService) {
        this(themeManager, new ServiceSetup(participantService, eventService, registrationService));
    }

    private ParticipantsPanel(ThemeManager themeManager, ServiceSetup setup) {
        super(new BorderLayout(0, 0));
        this.themeManager = themeManager;
        this.participantService = setup.service();
        this.eventService = setup.eventService();
        this.registrationService = setup.registrationService();

        editAction = new AbstractAction("View / Edit") {
            @Override
            public void actionPerformed(ActionEvent event) {
                selectedParticipant().ifPresent(ParticipantsPanel.this::openEditDialog);
            }
        };
        archiveAction = new AbstractAction("Archive") {
            @Override
            public void actionPerformed(ActionEvent event) {
                selectedParticipant().ifPresent(ParticipantsPanel.this::confirmArchive);
            }
        };
        eventsAction = new AbstractAction("Events") {
            @Override
            public void actionPerformed(ActionEvent event) {
                selectedParticipant().ifPresent(ParticipantsPanel.this::openParticipantEvents);
            }
        };
        editButton = new JButton(editAction);
        archiveButton = new JButton(archiveAction);
        eventsButton = new JButton(eventsAction);
        editAction.setEnabled(false);
        archiveAction.setEnabled(false);
        eventsAction.setEnabled(false);

        searchTimer = new Timer(250, event -> refreshData());
        searchTimer.setRepeats(false);
        configureSearch();
        configureTable();
        buildPanel();
        installKeyBindings();
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (isShowing()) {
                    activate();
                } else {
                    deactivate();
                }
            }
        });
        themeManager.addThemeChangeListener(themeListener);
        themeListenerRegistered = true;
        applyTheme(themeManager.getCurrentTheme());
    }

    private static ServiceSetup resolveService() {
        try {
            Database database = new Database(AppConfig.load());
            return new ServiceSetup(
                    new ParticipantService(database),
                    new EventService(database),
                    new RegistrationService(database));
        } catch (java.io.IOException | RuntimeException exception) {
            LOGGER.log(Level.SEVERE, "Unable to initialize the participant service.", exception);
            return new ServiceSetup(null, null, null);
        }
    }

    private void configureSearch() {
        searchField.setPreferredSize(new Dimension(280, 36));
        searchField.putClientProperty("JTextField.placeholderText", "Search participants");
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent event) {
                searchTimer.restart();
                updateClearButton();
            }

            @Override
            public void removeUpdate(DocumentEvent event) {
                searchTimer.restart();
                updateClearButton();
            }

            @Override
            public void changedUpdate(DocumentEvent event) {
                searchTimer.restart();
                updateClearButton();
            }
        });
        clearSearchButton.addActionListener(event -> searchField.setText(""));
        clearSearchButton.setVisible(false);
        clearStateButton.addActionListener(event -> searchField.setText(""));
    }

    private void configureTable() {
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowHeight(40);
        table.setFillsViewportHeight(true);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.getColumnModel().getColumn(0).setPreferredWidth(130);
        table.getColumnModel().getColumn(1).setPreferredWidth(140);
        table.getColumnModel().getColumn(2).setPreferredWidth(220);
        table.getColumnModel().getColumn(3).setPreferredWidth(140);
        table.getColumnModel().getColumn(4).setPreferredWidth(170);
        table.getColumnModel().getColumn(5).setPreferredWidth(120);
        table.setDefaultRenderer(LocalDateTime.class, new DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                setText(value instanceof LocalDateTime dateTime
                        ? DATE_FORMAT.format(dateTime)
                        : "—");
            }
        });
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                updateSelectionActions();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    selectedParticipant().ifPresent(ParticipantsPanel.this::openEditDialog);
                }
            }

            @Override
            public void mousePressed(MouseEvent event) {
                showContextMenu(event);
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                showContextMenu(event);
            }
        });
        table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "editParticipant");
        table.getActionMap().put("editParticipant", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                selectedParticipant().ifPresent(ParticipantsPanel.this::openEditDialog);
            }
        });
    }

    private void buildPanel() {
        JPanel titles = new JPanel(new GridLayout(3, 1, 0, 3));
        titles.setOpaque(false);
        JLabel title = new JLabel("Participants");
        title.setFont(UIManager.getFont(ThemeManager.PAGE_TITLE_FONT_KEY));
        JLabel subtitle = new JLabel("Manage your active event participants.");
        subtitle.setFont(UIManager.getFont(ThemeManager.SECONDARY_FONT_KEY));
        countLabel.setFont(UIManager.getFont(ThemeManager.METADATA_FONT_KEY));
        titles.add(title);
        titles.add(subtitle);
        titles.add(countLabel);

        addButton.putClientProperty("JButton.buttonType", "roundRect");
        addButton.setIcon(Icons.get("user-plus.svg").orElse(null));
        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(4, 0, 14, 0));
        header.add(titles, BorderLayout.CENTER);
        header.add(addButton, BorderLayout.EAST);

        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createMatteBorder(
                1, 0, 1, 0, UIManager.getColor("Evently.border")));
        toolbar.add(new JLabel("Search"));
        toolbar.add(searchField);
        toolbar.add(clearSearchButton);
        JButton resetButton = new JButton("Reset");
        resetButton.addActionListener(event -> searchField.setText(""));
        toolbar.add(resetButton);
        toolbar.add(editButton);
        toolbar.add(eventsButton);
        toolbar.add(archiveButton);
        refreshButton.putClientProperty("JButton.buttonType", "roundRect");
        toolbar.add(refreshButton);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(toolbar, BorderLayout.SOUTH);

        JScrollPane tableScroll = new JScrollPane(table);
        tableScroll.setBorder(BorderFactory.createMatteBorder(
                0, 0, 1, 0, UIManager.getColor("Evently.border")));
        tableScroll.getViewport().setBackground(UIManager.getColor("Evently.surface"));
        displayPanel.add(tableScroll, "table");
        displayPanel.add(statePanel, "state");
        ((CardLayout) displayPanel.getLayout()).show(displayPanel, "state");

        GridBagConstraints stateConstraints = new GridBagConstraints();
        stateConstraints.gridx = 0;
        stateConstraints.gridy = 0;
        stateConstraints.insets = new Insets(8, 8, 8, 8);
        statePanel.add(stateLabel, stateConstraints);
        stateConstraints.gridy++;
        statePanel.add(stateActionButton, stateConstraints);
        stateConstraints.gridy++;
        statePanel.add(clearStateButton, stateConstraints);
        stateActionButton.setVisible(false);
        clearStateButton.setVisible(false);

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setOpaque(false);
        content.add(top, BorderLayout.NORTH);
        content.add(displayPanel, BorderLayout.CENTER);
        setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        add(content, BorderLayout.CENTER);

        contextMenu.add(new JMenuItem(editAction));
        contextMenu.add(new JMenuItem(eventsAction));
        contextMenu.add(new JMenuItem(archiveAction));
        contextMenu.addSeparator();
        contextMenu.add(refreshMenuItem);
        updateSelectionActions();
    }

    private void installKeyBindings() {
        getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK), "focusParticipantSearch");
        getActionMap().put("focusParticipantSearch", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                focusSearch();
            }
        });
    }

    public void setNewParticipantAction(Action action) {
        newParticipantAction = action;
        addButton.setAction(action);
        addButton.setText("Add Participant");
        addButton.setIcon(Icons.get("user-plus.svg").orElse(null));
        addButton.putClientProperty("JButton.buttonType", "roundRect");
        stateActionButton.setAction(action);
        stateActionButton.setText("Add Participant");
        stateActionButton.putClientProperty("JButton.buttonType", "roundRect");
    }

    public void setRefreshAction(Action action) {
        refreshAction = action;
        refreshButton.setAction(action);
        refreshButton.setText("Refresh");
        refreshMenuItem.setAction(action);
        refreshMenuItem.setText("Refresh");
        refreshButton.putClientProperty("JButton.buttonType", "roundRect");
        if (stateLabel.getText().startsWith("Could not load")) {
            stateActionButton.setAction(action);
            stateActionButton.setText("Retry");
        }
    }

    public void openCreateDialog() {
        if (participantService == null) {
            showServiceUnavailable();
            return;
        }
        ParticipantFormDialog dialog = new ParticipantFormDialog(
                SwingUtilities.getWindowAncestor(this),
                participantService,
                themeManager,
                ParticipantFormDialog.Mode.CREATE,
                null);
        dialog.setVisible(true);
    }

    private void openParticipantEvents(Participant participant) {
        if (participantService == null
                || eventService == null
                || registrationService == null) {
            ToastManager.show(SwingUtilities.getWindowAncestor(this),
                    ToastType.ERROR, "Participant event management is unavailable.");
            return;
        }
        ParticipantEventsDialog dialog = new ParticipantEventsDialog(
                SwingUtilities.getWindowAncestor(this),
                participant,
                participantService,
                eventService,
                registrationService,
                themeManager);
        dialog.setVisible(true);
    }

    public void focusSearch() {
        searchField.requestFocusInWindow();
        searchField.selectAll();
    }

    @Override
    public void refreshData() {
        if (participantService == null) {
            showState("Could not initialize participant management.", PanelState.ERROR);
            return;
        }

        long sequence = loadSequence.incrementAndGet();
        if (loadWorker != null && !loadWorker.isDone()) {
            loadWorker.cancel(true);
        }
        String query = searchField.getText().trim();
        showState("Loading participants...", PanelState.LOADING);
        loadWorker = new SwingWorker<>() {
            @Override
            protected ParticipantLoad doInBackground() {
                List<Participant> participants = participantService.search(query);
                long count = participantService.countActiveParticipants();
                return new ParticipantLoad(participants, count);
            }

            @Override
            protected void done() {
                if (sequence != loadSequence.get()) {
                    return;
                }
                loadWorker = null;
                try {
                    ParticipantLoad result = get();
                    tableModel.setParticipants(result.participants());
                    countLabel.setText(result.activeCount() + " active");
                    updateSelectionActions();
                    if (result.participants().isEmpty()) {
                        showState(query.isEmpty()
                                ? "No participants have been added yet."
                                : "No participants match your search.", query.isEmpty()
                                ? PanelState.EMPTY
                                : PanelState.NO_RESULTS);
                    } else {
                        ((CardLayout) displayPanel.getLayout()).show(displayPanel, "table");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    LOGGER.log(Level.SEVERE, "Participant loading was interrupted.", exception);
                    showLoadError();
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause() == null
                            ? exception
                            : exception.getCause();
                    LOGGER.log(Level.SEVERE, "Unable to load participants.", cause);
                    showLoadError();
                }
            }
        };
        loadWorker.execute();
    }

    private void showLoadError() {
        showState("Could not load participants. Try refreshing.", PanelState.ERROR);
        ToastManager.show(
                SwingUtilities.getWindowAncestor(this),
                ToastType.ERROR,
                "Could not load participants.");
    }

    private void showState(String message, PanelState state) {
        stateLabel.setText(message);
        stateLabel.setFont(UIManager.getFont(state == PanelState.ERROR
                ? ThemeManager.SECONDARY_FONT_KEY
                : ThemeManager.BODY_FONT_KEY));
        stateActionButton.setVisible(false);
        clearStateButton.setVisible(false);
        if (state == PanelState.EMPTY) {
            stateActionButton.setVisible(true);
            stateActionButton.setEnabled(newParticipantAction != null);
        } else if (state == PanelState.NO_RESULTS) {
            clearStateButton.setVisible(true);
        } else if (state == PanelState.ERROR) {
            stateActionButton.setVisible(true);
            stateActionButton.setEnabled(refreshAction != null);
        }
        statePanel.revalidate();
        statePanel.repaint();
        ((CardLayout) displayPanel.getLayout()).show(displayPanel, "state");
    }

    private void showServiceUnavailable() {
        ToastManager.show(
                SwingUtilities.getWindowAncestor(this),
                ToastType.ERROR,
                "Participant management is unavailable.");
    }

    private void openEditDialog(Participant participant) {
        if (participantService == null) {
            showServiceUnavailable();
            return;
        }
        ParticipantFormDialog dialog = new ParticipantFormDialog(
                SwingUtilities.getWindowAncestor(this),
                participantService,
                themeManager,
                ParticipantFormDialog.Mode.EDIT,
                participant);
        dialog.setVisible(true);
    }

    private void confirmArchive(Participant participant) {
        int choice = JOptionPane.showConfirmDialog(
                SwingUtilities.getWindowAncestor(this),
                "Archive " + participant.firstName() + " " + participant.lastName()
                        + "?\nThis hides the participant from active lists. Existing event registrations are preserved.",
                "Archive Participant",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION || archiveRunning) {
            return;
        }
        archiveRunning = true;
        updateSelectionActions();
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return participantService.archive(participant.id());
            }

            @Override
            protected void done() {
                archiveRunning = false;
                updateSelectionActions();
                try {
                    if (get()) {
                        ToastManager.show(
                                SwingUtilities.getWindowAncestor(ParticipantsPanel.this),
                                ToastType.SUCCESS,
                                "Participant archived.");
                    } else {
                        ToastManager.show(
                                SwingUtilities.getWindowAncestor(ParticipantsPanel.this),
                                ToastType.WARNING,
                                "The participant is no longer active.");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    LOGGER.log(Level.SEVERE, "Participant archive was interrupted.", exception);
                    ToastManager.show(
                            SwingUtilities.getWindowAncestor(ParticipantsPanel.this),
                            ToastType.ERROR,
                            "Could not archive the participant.");
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause() == null
                            ? exception
                            : exception.getCause();
                    LOGGER.log(Level.SEVERE, "Unable to archive participant.", cause);
                    ToastManager.show(
                            SwingUtilities.getWindowAncestor(ParticipantsPanel.this),
                            ToastType.ERROR,
                            cause instanceof ParticipantDataException
                                    ? cause.getMessage()
                                    : "Could not archive the participant.");
                }
            }
        }.execute();
    }

    private void showContextMenu(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int row = table.rowAtPoint(event.getPoint());
        if (row >= 0) {
            table.setRowSelectionInterval(row, row);
        } else {
            table.clearSelection();
        }
        updateSelectionActions();
        contextMenu.show(event.getComponent(), event.getX(), event.getY());
    }

    private Optional<Participant> selectedParticipant() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            return Optional.empty();
        }
        return Optional.of(tableModel.getParticipant(table.convertRowIndexToModel(viewRow)));
    }

    private void updateSelectionActions() {
        boolean selected = table.getSelectedRow() >= 0;
        editAction.setEnabled(selected && !archiveRunning);
        eventsAction.setEnabled(selected && !archiveRunning);
        archiveAction.setEnabled(selected && !archiveRunning);
    }

    private void updateClearButton() {
        clearSearchButton.setVisible(!searchField.getText().isEmpty());
    }

    private void activate() {
        if (dataListenerRegistered) {
            return;
        }
        dataListenerRegistered = true;
        DataChangeBus.register(dataListener);
        refreshData();
    }

    private void deactivate() {
        searchTimer.stop();
        if (loadWorker != null && !loadWorker.isDone()) {
            loadSequence.incrementAndGet();
            loadWorker.cancel(true);
            loadWorker = null;
        }
        if (dataListenerRegistered) {
            DataChangeBus.unregister(dataListener);
            dataListenerRegistered = false;
        }
    }

    private void applyTheme(Theme theme) {
        setBackground(theme.background());
        statePanel.setBackground(theme.background());
        stateLabel.setForeground(theme.primaryText());
        countLabel.setForeground(theme.secondaryText());
        table.setBackground(theme.surface());
        table.setForeground(theme.primaryText());
        table.setGridColor(theme.divider());
        table.setSelectionBackground(theme.selectedBackground());
        table.setSelectionForeground(theme.primaryText());
        table.getTableHeader().setBackground(theme.surface());
        table.getTableHeader().setForeground(theme.primaryText());
    }

    @Override
    public void addNotify() {
        super.addNotify();
        if (!themeListenerRegistered) {
            themeManager.addThemeChangeListener(themeListener);
            themeListenerRegistered = true;
        }
        if (isShowing()) {
            activate();
        }
    }

    @Override
    public void removeNotify() {
        deactivate();
        if (themeListenerRegistered) {
            themeManager.removeThemeChangeListener(themeListener);
            themeListenerRegistered = false;
        }
        super.removeNotify();
    }

    private enum PanelState {
        LOADING,
        EMPTY,
        NO_RESULTS,
        ERROR
    }

    private record ParticipantLoad(List<Participant> participants, long activeCount) {
    }

    private record ServiceSetup(
            ParticipantService service,
            EventService eventService,
            RegistrationService registrationService) {
    }
}
