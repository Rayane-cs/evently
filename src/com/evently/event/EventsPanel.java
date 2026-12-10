package com.evently.event;

import com.evently.core.DataChangeBus;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.Refreshable;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import com.evently.core.ui.ToastManager.ToastType;
import com.evently.event.model.Category;
import com.evently.event.model.Event;
import com.evently.event.model.EventStatus;
import com.evently.event.service.EventDataException;
import com.evently.event.service.EventService;
import com.evently.participant.service.ParticipantService;
import com.evently.registration.service.RegistrationService;
import com.formdev.flatlaf.util.Animator;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.JPopupMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.RowSorter;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Events table/card browsing screen. */
public final class EventsPanel extends JPanel implements Refreshable {
    private static final Logger LOGGER = Logger.getLogger(EventsPanel.class.getName());
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("MMM d, yyyy  HH:mm");

    private final ThemeManager themeManager;
    private final EventService eventService;
    private final ParticipantService participantService;
    private final RegistrationService registrationService;
    private final EventTableModel tableModel = new EventTableModel();
    private final JTable table = new JTable(tableModel);
    private final JTextField searchField = new JTextField();
    private final JComboBox<CategoryChoice> categoryFilter = new JComboBox<>();
    private final JComboBox<StatusChoice> statusFilter = new JComboBox<>();
    private final JButton tableButton = new JButton("Table");
    private final JButton cardButton = new JButton("Cards");
    private final JPanel cardsPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 12));
    private final CardLayout displayLayout = new CardLayout();
    private final JPanel displayPanel = new JPanel(displayLayout);
    private final EventDetailsPanel detailsPanel;
    private final JSplitPane detailsSplit;
    private final JLabel stateLabel = new JLabel();
    private final JPanel statePanel = new JPanel(new GridBagLayout());
    private final Timer searchTimer;
    private final AtomicInteger loadSequence = new AtomicInteger();
    private Animator detailsAnimator;
    private Integer selectedEventId;
    private boolean archiveInProgress;
    private String activeView = "table";
    private boolean categoriesLoaded;
    private final DataChangeBus.ChangeListener dataListener =
            type -> {
                if (type == DataChangeBus.ChangeType.EVENT_CREATED
                        || type == DataChangeBus.ChangeType.EVENT_UPDATED
                        || type == DataChangeBus.ChangeType.EVENT_ARCHIVED) {
                    refreshEvents();
                }
            };
    private final Consumer<Theme> themeListener = this::applyTheme;

    public EventsPanel(ThemeManager themeManager) {
        super(new BorderLayout());
        this.themeManager = themeManager;

        EventService resolvedService;
        ParticipantService resolvedParticipantService;
        RegistrationService resolvedRegistrationService;
        try {
            Database database = new Database(AppConfig.load());
            resolvedService = new EventService(database);
            resolvedParticipantService = new ParticipantService(database);
            resolvedRegistrationService = new RegistrationService(database);
        } catch (Exception exception) {
            LOGGER.log(Level.SEVERE, "Could not initialize Events screen services.", exception);
            resolvedService = null;
            resolvedParticipantService = null;
            resolvedRegistrationService = null;
        }
        eventService = resolvedService;
        participantService = resolvedParticipantService;
        registrationService = resolvedRegistrationService;

        JPanel header = createHeader();
        JPanel toolbar = createToolbar();
        JScrollPane tableScroll = createTableView();
        JScrollPane cardsScroll = createCardView();

        displayPanel.add(tableScroll, "table");
        displayPanel.add(cardsScroll, "cards");
        displayPanel.add(statePanel, "state");
        displayLayout.show(displayPanel, "state");
        displayPanel.setMinimumSize(new Dimension(0, 0));

        detailsPanel = new EventDetailsPanel(
                themeManager, eventService, participantService, registrationService,
                this::closeDetails);
        detailsPanel.setActions(this::openEditDialog, this::archiveEvent);
        detailsPanel.setVisible(false);
        detailsSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, displayPanel, detailsPanel);
        detailsSplit.setBorder(null);
        detailsSplit.setResizeWeight(1.0);
        detailsSplit.setContinuousLayout(true);
        detailsSplit.setOneTouchExpandable(false);
        detailsSplit.setDividerSize(0);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(header, BorderLayout.NORTH);
        top.add(toolbar, BorderLayout.SOUTH);

        setBackground(themeManager.getCurrentTheme().background());
        add(top, BorderLayout.NORTH);
        add(detailsSplit, BorderLayout.CENTER);

        searchTimer = new Timer(250, event -> refreshData());
        searchTimer.setRepeats(false);
        searchField.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                debounce();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                debounce();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                debounce();
            }

            private void debounce() {
                searchTimer.restart();
            }
        });

        DataChangeBus.register(dataListener);
        themeManager.addThemeChangeListener(themeListener);
        refreshData();
    }

    private JPanel createHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.setBorder(BorderFactory.createEmptyBorder(4, 0, 16, 0));

        JPanel titles = new JPanel(new GridLayout(2, 1, 0, 2));
        titles.setOpaque(false);
        JLabel title = new JLabel("Events");
        title.setFont(UIManager.getFont("Evently.pageTitleFont"));
        JLabel description = new JLabel("Browse and manage event schedules.");
        description.setFont(UIManager.getFont("Evently.secondaryFont"));
        titles.add(title);
        titles.add(description);
        header.add(titles, BorderLayout.WEST);

        JButton newEvent = new JButton("New Event");
        newEvent.putClientProperty("JButton.buttonType", "roundRect");
        newEvent.addActionListener(event -> openCreateDialog());
        header.add(newEvent, BorderLayout.EAST);
        return header;
    }

    private JPanel createToolbar() {
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        toolbar.setOpaque(false);
        toolbar.setBorder(BorderFactory.createMatteBorder(1, 0, 1, 0,
                UIManager.getColor("Evently.border")));

        JLabel searchLabel = new JLabel("Search");
        searchField.setPreferredSize(new Dimension(220, 34));
        statusFilter.addItem(new StatusChoice("All statuses", null));
        statusFilter.addItem(new StatusChoice("Upcoming", EventStatus.UPCOMING));
        statusFilter.addItem(new StatusChoice("Ongoing", EventStatus.ONGOING));
        statusFilter.addItem(new StatusChoice("Completed", EventStatus.COMPLETED));
        statusFilter.addItem(new StatusChoice("Cancelled", EventStatus.CANCELLED));

        categoryFilter.addItem(new CategoryChoice("All Categories", null));
        categoryFilter.addActionListener(event -> refreshData());
        statusFilter.addActionListener(event -> refreshData());

        JButton reset = new JButton("Reset Filters");
        reset.addActionListener(event -> resetFilters());
        tableButton.addActionListener(event -> {
            activeView = "table";
            cardsPanel.putClientProperty("activeView", "table");
            displayLayout.show(displayPanel, "table");
            updateViewButtons();
        });
        cardButton.addActionListener(event -> {
            activeView = "cards";
            cardsPanel.putClientProperty("activeView", "cards");
            displayLayout.show(displayPanel, "cards");
            updateViewButtons();
        });

        toolbar.add(searchLabel);
        toolbar.add(searchField);
        toolbar.add(categoryFilter);
        toolbar.add(statusFilter);
        toolbar.add(reset);
        toolbar.add(tableButton);
        toolbar.add(cardButton);
        return toolbar;
    }

    private JScrollPane createTableView() {
        table.setRowHeight(38);
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(true);
        table.setSelectionMode(javax.swing.ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(EventStatus.class, new StatusRenderer());
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer());

        table.getColumnModel().getColumn(0).setPreferredWidth(220);
        table.getColumnModel().getColumn(1).setPreferredWidth(120);
        table.getColumnModel().getColumn(2).setPreferredWidth(160);
        table.getColumnModel().getColumn(3).setPreferredWidth(160);
        table.getColumnModel().getColumn(4).setPreferredWidth(180);
        table.getColumnModel().getColumn(5).setPreferredWidth(90);
        table.getColumnModel().getColumn(6).setPreferredWidth(110);
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) {
                    prepareSelectedEvent();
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
        table.getInputMap(javax.swing.JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "openEvent");
        table.getActionMap().put("openEvent", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                prepareSelectedEvent();
            }
        });

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0,
                UIManager.getColor("Evently.border")));
        return scroll;
    }

    private JScrollPane createCardView() {
        cardsPanel.setOpaque(false);
        cardsPanel.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JScrollPane scroll = new JScrollPane(cardsPanel);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private void prepareSelectedEvent() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) {
            ToastManager.show(
                    SwingUtilities.getWindowAncestor(this),
                    ToastType.WARNING,
                    "Select an event to view details.");
            return;
        }
        int modelRow = table.convertRowIndexToModel(viewRow);
        Event event = tableModel.getEvent(modelRow);
        showEventDetails(event);
    }

    private void showEventDetails(Event event) {
        selectedEventId = event.id();
        detailsPanel.showEvent(event.id());
        if (!detailsPanel.isVisible()) {
            animateDetails(true);
        }
    }

    public void selectEventAndOpenDetails(int eventId) {
        if (eventService == null) {
            ToastManager.show(SwingUtilities.getWindowAncestor(this),
                    ToastType.ERROR, "The event service is unavailable.");
            return;
        }
        new SwingWorker<Event, Void>() {
            @Override
            protected Event doInBackground() {
                return eventService.findById(eventId).orElse(null);
            }

            @Override
            protected void done() {
                try {
                    Event event = get();
                    if (event == null) {
                        ToastManager.show(SwingUtilities.getWindowAncestor(EventsPanel.this),
                                ToastType.WARNING, "The event is no longer available.");
                        return;
                    }
                    showEventDetails(event);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                } catch (java.util.concurrent.ExecutionException exception) {
                    LOGGER.log(Level.SEVERE, "Unable to open event details from dashboard.",
                            exception.getCause());
                }
            }
        }.execute();
    }

    private void closeDetails() {
        selectedEventId = null;
        detailsPanel.clearEvent();
        if (detailsPanel.isVisible()) {
            animateDetails(false);
        }
    }

    private void animateDetails(boolean opening) {
        boolean interrupted = detailsAnimator != null && detailsAnimator.isRunning();
        if (interrupted) {
            detailsAnimator.cancel();
        }
        if (opening && detailsPanel.isVisible() && !interrupted) {
            return;
        }
        int width = detailsSplit.getWidth();
        if (width <= 0) {
            detailsPanel.setVisible(opening);
            detailsSplit.setDividerSize(opening ? 6 : 0);
            detailsSplit.setDividerLocation(opening ? 0.65 : 1.0);
            return;
        }

        int dividerSize = 6;
        int startWidth = detailsPanel.isVisible() ? detailsPanel.getWidth() : 0;
        int endWidth = opening
                ? Math.min(420, Math.max(380, (width - dividerSize) / 3))
                : 0;
        if (opening) {
            detailsPanel.setVisible(true);
            detailsSplit.setDividerSize(dividerSize);
            detailsSplit.setDividerLocation(width - dividerSize);
        }

        detailsAnimator = new Animator(210, new Animator.TimingTarget() {
            @Override
            public void timingEvent(float fraction) {
                float eased = 1 - (float) Math.pow(1 - fraction, 3);
                int currentWidth = Math.round(startWidth + (endWidth - startWidth) * eased);
                int divider = detailsSplit.getDividerSize();
                detailsSplit.setDividerLocation(Math.max(
                        0, detailsSplit.getWidth() - divider - currentWidth));
            }

            @Override
            public void end() {
                if (!opening) {
                    detailsPanel.setVisible(false);
                    detailsSplit.setDividerSize(0);
                    detailsSplit.setDividerLocation(detailsSplit.getWidth());
                }
            }
        });
        detailsAnimator.start();
    }

    public void focusSearch() {
        searchField.requestFocusInWindow();
        searchField.selectAll();
    }

    public void openCreateDialog() {
        if (eventService == null) {
            ToastManager.show(
                    SwingUtilities.getWindowAncestor(this),
                    ToastType.ERROR,
                    "The event service is unavailable.");
            return;
        }
        EventFormDialog dialog = new EventFormDialog(
                SwingUtilities.getWindowAncestor(this),
                eventService,
                themeManager,
                EventFormDialog.Mode.CREATE,
                null);
        dialog.setVisible(true);
    }

    private void openEditDialog(Event event) {
        if (eventService == null) {
            ToastManager.show(
                    SwingUtilities.getWindowAncestor(this),
                    ToastType.ERROR,
                    "The event service is unavailable.");
            return;
        }
        EventFormDialog dialog = new EventFormDialog(
                SwingUtilities.getWindowAncestor(this),
                eventService,
                themeManager,
                EventFormDialog.Mode.EDIT,
                event);
        dialog.setVisible(true);
    }

    public boolean isEventActionFocused() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return isWithin(focus, table) || isWithin(focus, detailsPanel);
    }

    public void editSelectedEvent() {
        Event selected = getSelectedEventForAction();
        if (selected == null) {
            ToastManager.show(SwingUtilities.getWindowAncestor(this),
                    ToastType.WARNING, "Select an event to edit.");
            return;
        }
        openEditDialog(selected);
    }

    public void archiveSelectedEvent() {
        Event selected = getSelectedEventForAction();
        if (selected == null) {
            ToastManager.show(SwingUtilities.getWindowAncestor(this),
                    ToastType.WARNING, "Select an event to archive.");
            return;
        }
        archiveEvent(selected);
    }

    private Event getSelectedEventForAction() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (isWithin(focus, detailsPanel)) {
            return detailsPanel.getCurrentEvent();
        }
        if (isWithin(focus, table)) {
            int viewRow = table.getSelectedRow();
            return viewRow < 0
                    ? null
                    : tableModel.getEvent(table.convertRowIndexToModel(viewRow));
        }
        if (selectedEventId != null) {
            return detailsPanel.getCurrentEvent();
        }
        int viewRow = table.getSelectedRow();
        if (viewRow >= 0) {
            return tableModel.getEvent(table.convertRowIndexToModel(viewRow));
        }
        return null;
    }

    private static boolean isWithin(Component component, Component ancestor) {
        return component != null && (component == ancestor
                || SwingUtilities.isDescendingFrom(component, ancestor));
    }

    private void showContextMenu(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        int viewRow = table.rowAtPoint(event.getPoint());
        if (viewRow < 0) {
            return;
        }
        table.setRowSelectionInterval(viewRow, viewRow);
        int modelRow = table.convertRowIndexToModel(viewRow);
        Event selected = tableModel.getEvent(modelRow);

        JPopupMenu menu = new JPopupMenu();
        JMenuItem details = new JMenuItem("View details");
        details.addActionListener(action -> showEventDetails(selected));
        JMenuItem edit = new JMenuItem("Edit");
        edit.addActionListener(action -> openEditDialog(selected));
        JMenuItem archive = new JMenuItem("Archive");
        archive.addActionListener(action -> archiveEvent(selected));
        menu.add(details);
        menu.add(edit);
        menu.add(archive);
        menu.show(event.getComponent(), event.getX(), event.getY());
    }

    private void archiveEvent(Event event) {
        if (archiveInProgress) {
            return;
        }
        if (eventService == null) {
            ToastManager.show(SwingUtilities.getWindowAncestor(this),
                    ToastType.ERROR, "The event service is unavailable.");
            return;
        }
        int choice = JOptionPane.showConfirmDialog(
                SwingUtilities.getWindowAncestor(this),
                "Archive \"" + event.name() + "\"?\nThe event record will be hidden.",
                "Archive Event",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) {
            return;
        }
        archiveInProgress = true;
        new SwingWorker<Boolean, Void>() {
            @Override
            protected Boolean doInBackground() {
                return eventService.archive(event.id());
            }

            @Override
            protected void done() {
                try {
                    if (get()) {
                        ToastManager.show(SwingUtilities.getWindowAncestor(EventsPanel.this),
                                ToastType.SUCCESS, "Event archived.");
                    } else {
                        ToastManager.show(SwingUtilities.getWindowAncestor(EventsPanel.this),
                                ToastType.WARNING, "The event is no longer available.");
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    LOGGER.log(Level.SEVERE, "Interrupted while archiving event.", exception);
                    ToastManager.show(SwingUtilities.getWindowAncestor(EventsPanel.this),
                            ToastType.ERROR, "Could not archive the event.");
                } catch (java.util.concurrent.ExecutionException exception) {
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    LOGGER.log(Level.SEVERE, "Unable to archive event.", cause);
                    ToastManager.show(SwingUtilities.getWindowAncestor(EventsPanel.this),
                            ToastType.ERROR, cause instanceof EventDataException
                                    ? cause.getMessage()
                                    : "Could not archive the event.");
                } finally {
                    archiveInProgress = false;
                }
            }
        }.execute();
    }

    private void resetFilters() {
        searchField.setText("");
        categoryFilter.setSelectedIndex(0);
        statusFilter.setSelectedIndex(0);
        refreshData();
    }

    @Override
    public void refreshData() {
        if (selectedEventId != null) {
            detailsPanel.refreshData();
        }
        refreshEvents();
    }

    private void refreshEvents() {
        if (eventService == null) {
            showState("Could not initialize the event service.", true);
            return;
        }
        showState("Loading events...", false);
        int sequence = loadSequence.incrementAndGet();
        CategoryChoice categoryChoice =
                (CategoryChoice) categoryFilter.getSelectedItem();
        StatusChoice statusChoice = (StatusChoice) statusFilter.getSelectedItem();
        Integer categoryId = categoryChoice == null ? null : categoryChoice.id();
        EventStatus status = statusChoice == null ? null : statusChoice.status();
        String search = searchField.getText().trim();
        String effectiveSearch = search.isEmpty() ? null : search;

        new SwingWorker<SearchResult, Void>() {
            @Override
            protected SearchResult doInBackground() {
                List<Category> categories = categoriesLoaded
                        ? List.of()
                        : eventService.listCategories();
                List<Event> events = eventService.search(effectiveSearch, categoryId, status);
                return new SearchResult(events, categories);
            }

            @Override
            protected void done() {
                if (sequence != loadSequence.get()) {
                    return;
                }
                try {
                    SearchResult result = get();
                    updateCategories(result.categories());
                    List<Event> events = result.events();
                    showEvents(events);
                } catch (Exception exception) {
                    Throwable cause = exception.getCause();
                    if (cause instanceof EventDataException) {
                        showState("Could not load events. Try refreshing.", true);
                    } else {
                        showState("Could not load events. Try refreshing.", true);
                    }
                    ToastManager.show(SwingUtilities.getWindowAncestor(EventsPanel.this),
                            ToastType.ERROR,
                            "Could not load events.");
                }
            }
        }.execute();
    }

    private void updateCategories(List<Category> loadedCategories) {
        if (categoriesLoaded) {
            return;
        }
        if (loadedCategories.isEmpty()) {
            categoriesLoaded = true;
            return;
        }
        List<Category> categories = loadedCategories;
        CategoryChoice selected = (CategoryChoice) categoryFilter.getSelectedItem();
        Integer selectedId = selected == null ? null : selected.id();
        categoryFilter.setSelectedItem(null);
        categoryFilter.removeAllItems();
        categoryFilter.addItem(new CategoryChoice("All Categories", null));
        for (Category category : categories) {
            CategoryChoice choice = new CategoryChoice(category.name(), category.id());
            categoryFilter.addItem(choice);
            if (selectedId != null && selectedId.equals(category.id())) {
                categoryFilter.setSelectedItem(choice);
            }
        }
        categoriesLoaded = true;
    }

    private void showEvents(List<Event> events) {
        tableModel.setEvents(events);
        restoreSelectedEvent();
        cardsPanel.removeAll();
        if (events.isEmpty()) {
            String search = searchField.getText().trim();
            if (search.isEmpty()
                    && categoryFilter.getSelectedIndex() == 0
                    && statusFilter.getSelectedIndex() == 0) {
                showState("No events have been created yet.", false);
            } else {
                showState("No events match the current filters.", false);
            }
            return;
        }
        for (Event event : events) {
            cardsPanel.add(createEventCard(event));
        }
        cardsPanel.revalidate();
        cardsPanel.repaint();
        displayLayout.show(displayPanel, activeView);
    }

    private void restoreSelectedEvent() {
        table.clearSelection();
        if (selectedEventId == null) {
            return;
        }
        for (int modelRow = 0; modelRow < tableModel.getRowCount(); modelRow++) {
            if (selectedEventId.equals(tableModel.getEvent(modelRow).id())) {
                int viewRow = table.convertRowIndexToView(modelRow);
                if (viewRow >= 0) {
                    table.setRowSelectionInterval(viewRow, viewRow);
                }
                return;
            }
        }
    }

    private JPanel createEventCard(Event event) {
        JPanel card = new JPanel(new BorderLayout());
        card.setPreferredSize(new Dimension(260, 190));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Evently.border")),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)));

        JLabel name = new JLabel(event.name());
        name.setFont(UIManager.getFont("Evently.sectionTitleFont"));
        card.add(name, BorderLayout.NORTH);

        JPanel details = new JPanel(new GridLayout(5, 1, 0, 4));
        details.setOpaque(false);
        details.add(new JLabel(event.categoryName()));
        details.add(new JLabel(DATE_TIME_FORMAT.format(event.startDateTime())));
        details.add(new JLabel("to " + DATE_TIME_FORMAT.format(event.endDateTime())));
        details.add(new JLabel(event.location()));
        details.add(new JLabel("Capacity: " + event.maxParticipants()));
        card.add(details, BorderLayout.CENTER);

        JLabel status = new JLabel(event.getStatus().name());
        status.setHorizontalAlignment(SwingConstants.RIGHT);
        status.setOpaque(true);
        status.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        status.setForeground(themeManager.getCurrentTheme().primaryText());
        status.setBackground(statusColor(event.getStatus(), themeManager.getCurrentTheme()));
        card.add(status, BorderLayout.SOUTH);

        card.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent mouseEvent) {
                if (mouseEvent.getClickCount() == 2) {
                    showEventDetails(event);
                }
            }

            @Override
            public void mouseEntered(MouseEvent event) {
                card.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UIManager.getColor("Evently.primary")),
                        BorderFactory.createEmptyBorder(12, 12, 12, 12)));
            }

            @Override
            public void mouseExited(MouseEvent event) {
                card.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(UIManager.getColor("Evently.border")),
                        BorderFactory.createEmptyBorder(12, 12, 12, 12)));
            }
        });
        applyTheme(themeManager.getCurrentTheme());
        return card;
    }

    private void showState(String message, boolean error) {
        statePanel.removeAll();
        stateLabel.setText(message);
        stateLabel.setFont(UIManager.getFont(error
                ? "Evently.secondaryFont"
                : "Evently.bodyFont"));
        GridBagConstraints constraints = new GridBagConstraints();
        if (error) {
            JButton retry = new JButton("Retry");
            retry.addActionListener(event -> refreshData());
            statePanel.add(stateLabel, constraints);
            constraints.gridy = 1;
            statePanel.add(retry, constraints);
        } else {
            statePanel.add(stateLabel, constraints);
        }
        statePanel.revalidate();
        statePanel.repaint();
        displayLayout.show(displayPanel, "state");
    }

    private void applyTheme(Theme theme) {
        setBackground(theme.background());
        cardsPanel.setBackground(theme.background());
        table.setBackground(theme.surface());
        table.setForeground(theme.primaryText());
        table.getTableHeader().setBackground(theme.surface());
        table.getTableHeader().setForeground(theme.primaryText());
        table.setSelectionBackground(theme.selectedBackground());
        table.setSelectionForeground(theme.primaryText());
        stateLabel.setForeground(theme.primaryText());
        updateCardTheme(cardsPanel, theme);
        updateViewButtons();
    }

    private void updateCardTheme(Component component, Theme theme) {
        if (component instanceof JPanel panel) {
            if (panel.getParent() == cardsPanel) {
                panel.setBackground(theme.cardBackground());
                panel.setBorder(BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(theme.border()),
                        BorderFactory.createEmptyBorder(12, 12, 12, 12)));
            } else {
                panel.setOpaque(false);
            }
        }
        if (component instanceof JLabel label) {
            if (!label.getText().matches(
                    "(?i)(UPCOMING|ONGOING|COMPLETED|CANCELLED)")) {
                label.setForeground(theme.primaryText());
            } else {
                label.setOpaque(true);
                label.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
                label.setBackground(statusColor(EventStatus.valueOf(label.getText()), theme));
                label.setForeground(theme.primaryText());
            }
        }
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                updateCardTheme(child, theme);
            }
        }
    }

    private static Color statusColor(EventStatus status, Theme theme) {
        return switch (status) {
            case UPCOMING -> theme.primary();
            case ONGOING -> theme.success();
            case COMPLETED -> theme.mutedText();
            case CANCELLED -> theme.error();
        };
    }

    private void updateViewButtons() {
        boolean tableActive = "table".equals(activeView);
        tableButton.setBackground(tableActive
                ? UIManager.getColor("Evently.selectedBackground")
                : UIManager.getColor("Evently.surface"));
        cardButton.setBackground(!tableActive
                ? UIManager.getColor("Evently.selectedBackground")
                : UIManager.getColor("Evently.surface"));
    }

    @Override
    public void addNotify() {
        super.addNotify();
        Window window = SwingUtilities.getWindowAncestor(this);
        if (window == null) {
            return;
        }
        window.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosed(java.awt.event.WindowEvent event) {
                dispose();
            }
        });
    }

    private void dispose() {
        searchTimer.stop();
        if (detailsAnimator != null) {
            detailsAnimator.cancel();
        }
        detailsPanel.dispose();
        DataChangeBus.unregister(dataListener);
        themeManager.removeThemeChangeListener(themeListener);
    }

    private record CategoryChoice(String label, Integer id) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record StatusChoice(String label, EventStatus status) {
        @Override
        public String toString() {
            return label;
        }
    }

    private record SearchResult(List<Event> events, List<Category> categories) {
    }

    private static final class StatusRenderer extends DefaultTableCellRenderer {
        StatusRenderer() {
            setHorizontalAlignment(SwingConstants.CENTER);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value,
                                                       boolean selected, boolean focus,
                                                       int row, int column) {
            Component component = super.getTableCellRendererComponent(
                    table, value, selected, focus, row, column);
            if (value instanceof EventStatus status) {
                Color color = switch (status) {
                    case UPCOMING -> UIManager.getColor("Evently.primary");
                    case ONGOING -> UIManager.getColor("Evently.success");
                    case COMPLETED -> UIManager.getColor("Evently.mutedText");
                    case CANCELLED -> UIManager.getColor("Evently.error");
                };
                setForeground(selected ? UIManager.getColor("Table.foreground") : color);
            }
            return component;
        }
    }
}
