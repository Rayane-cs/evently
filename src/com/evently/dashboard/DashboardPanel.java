package com.evently.dashboard;

import com.evently.app.NavigationManager;
import com.evently.core.DataChangeBus;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.Refreshable;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import com.evently.core.ui.ToastManager.ToastType;
import com.evently.event.EventsPanel;
import com.evently.participant.ParticipantsPanel;
import org.jfree.chart.ChartFactory;
import org.jfree.chart.ChartPanel;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.CategoryLabelPositions;
import org.jfree.chart.plot.PiePlot;
import org.jfree.chart.plot.CategoryPlot;
import org.jfree.chart.plot.PlotOrientation;
import org.jfree.data.category.DefaultCategoryDataset;
import org.jfree.data.general.DefaultPieDataset;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Window;
import java.time.LocalDate;
import java.time.Month;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Dashboard statistics, upcoming events, quick actions and charts. */
public final class DashboardPanel extends JPanel implements Refreshable {
    private static final Logger LOGGER = Logger.getLogger(DashboardPanel.class.getName());
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("MMM d, yyyy  HH:mm");

    private final ThemeManager themeManager;
    private final NavigationManager navigation;
    private final EventsPanel eventsPanel;
    private final ParticipantsPanel participantsPanel;
    private final DashboardService dashboardService;
    private final JLabel activeEventsValue = loadingLabel();
    private final JLabel upcomingEventsValue = loadingLabel();
    private final JLabel activeParticipantsValue = loadingLabel();
    private final JLabel eventsMonthValue = loadingLabel();
    private final JPanel upcomingPanel = new JPanel();
    private final JPanel chartsPanel = new JPanel(new GridLayout(1, 2, 12, 0));
    private final JPanel content = new JPanel(new BorderLayout(0, 16));
    private final AtomicInteger loadSequence = new AtomicInteger();
    private SwingWorker<DashboardData, Void> loadWorker;
    private DashboardData lastData;
    private final Consumer<Theme> themeListener = this::applyTheme;
    private final DataChangeBus.ChangeListener dataListener = type -> refreshData();
    private boolean disposed;

    public DashboardPanel(ThemeManager themeManager) {
        this(themeManager, null, null, null);
    }

    public DashboardPanel(
            ThemeManager themeManager,
            NavigationManager navigation,
            EventsPanel eventsPanel,
            ParticipantsPanel participantsPanel) {
        super(new BorderLayout());
        this.themeManager = themeManager;
        this.navigation = navigation;
        this.eventsPanel = eventsPanel;
        this.participantsPanel = participantsPanel;
        DashboardService resolved;
        try {
            resolved = new DashboardService(new Database(AppConfig.load()));
        } catch (Exception exception) {
            LOGGER.log(Level.SEVERE, "Unable to initialize dashboard service.", exception);
            resolved = null;
        }
        dashboardService = resolved;

        buildUi();
        themeManager.addThemeChangeListener(themeListener);
        DataChangeBus.register(dataListener);
        refreshData();
    }

    private void buildUi() {
        content.setOpaque(false);
        content.setBorder(BorderFactory.createEmptyBorder(20, 20, 20, 20));
        content.add(createHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel();
        body.setOpaque(false);
        body.setLayout(new javax.swing.BoxLayout(body, javax.swing.BoxLayout.Y_AXIS));
        body.add(createStats());
        body.add(javax.swing.Box.createVerticalStrut(12));
        body.add(createUpcomingAndActions());
        body.add(javax.swing.Box.createVerticalStrut(12));
        body.add(chartsPanel);
        chartsPanel.setPreferredSize(new Dimension(0, 280));
        chartsPanel.setMinimumSize(new Dimension(0, 220));

        content.add(body, BorderLayout.CENTER);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        add(scroll, BorderLayout.CENTER);
    }

    private JPanel createHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("Dashboard");
        title.setFont(UIManager.getFont(ThemeManager.PAGE_TITLE_FONT_KEY));
        JLabel date = new JLabel("Today, " + LocalDate.now()
                .format(DateTimeFormatter.ofPattern("MMMM d, yyyy")));
        date.setFont(UIManager.getFont(ThemeManager.SECONDARY_FONT_KEY));
        JLabel welcome = new JLabel("Overview of Evently activity.");
        welcome.setFont(UIManager.getFont(ThemeManager.SECONDARY_FONT_KEY));

        JPanel titles = new JPanel(new GridLayout(3, 1, 0, 2));
        titles.setOpaque(false);
        titles.add(title);
        titles.add(welcome);
        titles.add(date);
        header.add(titles, BorderLayout.WEST);

        JButton refresh = new JButton("Refresh");
        refresh.addActionListener(event -> refreshData());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.setOpaque(false);
        actions.add(refresh);
        header.add(actions, BorderLayout.EAST);
        return header;
    }

    private JPanel createStats() {
        JPanel stats = new JPanel(new GridLayout(1, 4, 12, 0));
        stats.setOpaque(false);
        stats.add(statCard("Total Events", "E", activeEventsValue));
        stats.add(statCard("Upcoming Events", "U", upcomingEventsValue));
        stats.add(statCard("Total Participants", "P", activeParticipantsValue));
        stats.add(statCard("Events This Month", "M", eventsMonthValue));
        return stats;
    }

    private JPanel statCard(String label, String icon, JLabel value) {
        JPanel card = new JPanel(new BorderLayout(10, 4));
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Evently.border")),
                BorderFactory.createEmptyBorder(14, 14, 14, 14)));
        JLabel iconLabel = new JLabel(icon);
        iconLabel.setFont(UIManager.getFont(ThemeManager.SECTION_TITLE_FONT_KEY));
        JLabel title = new JLabel(label);
        title.setFont(UIManager.getFont(ThemeManager.METADATA_FONT_KEY));
        value.setFont(UIManager.getFont(ThemeManager.PAGE_TITLE_FONT_KEY));
        JPanel text = new JPanel(new BorderLayout(0, 4));
        text.setOpaque(false);
        text.add(title, BorderLayout.NORTH);
        text.add(value, BorderLayout.CENTER);
        card.add(iconLabel, BorderLayout.WEST);
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    private JPanel createUpcomingAndActions() {
        JPanel row = new JPanel(new GridLayout(1, 2, 12, 0));
        row.setOpaque(false);

        JPanel upcomingCard = new JPanel(new BorderLayout(0, 8));
        upcomingCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Evently.border")),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)));
        JLabel heading = new JLabel("Upcoming Events");
        heading.setFont(UIManager.getFont(ThemeManager.SECTION_TITLE_FONT_KEY));
        JButton viewAll = new JButton("View All");
        viewAll.addActionListener(event -> navigateToEvents(null));
        JPanel upcomingHeader = new JPanel(new BorderLayout());
        upcomingHeader.setOpaque(false);
        upcomingHeader.add(heading, BorderLayout.WEST);
        upcomingHeader.add(viewAll, BorderLayout.EAST);
        upcomingPanel.setOpaque(false);
        upcomingPanel.setLayout(new javax.swing.BoxLayout(upcomingPanel, javax.swing.BoxLayout.Y_AXIS));
        upcomingCard.add(upcomingHeader, BorderLayout.NORTH);
        upcomingCard.add(upcomingPanel, BorderLayout.CENTER);

        JPanel actionsCard = new JPanel(new GridLayout(2, 2, 8, 8));
        actionsCard.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIManager.getColor("Evently.border")),
                BorderFactory.createEmptyBorder(12, 12, 12, 12)));
        JButton createEvent = new JButton("Create Event");
        createEvent.addActionListener(event -> {
            if (eventsPanel != null) {
                eventsPanel.openCreateDialog();
            }
        });
        JButton addParticipant = new JButton("Add Participant");
        addParticipant.addActionListener(event -> {
            if (participantsPanel != null) {
                participantsPanel.openCreateDialog();
            }
        });
        JButton viewEvents = new JButton("View Events");
        viewEvents.addActionListener(event -> navigateToEvents(null));
        JButton viewParticipants = new JButton("View Participants");
        viewParticipants.addActionListener(event -> {
            if (navigation != null) {
                navigation.navigate(NavigationManager.Page.PARTICIPANTS);
            }
        });
        actionsCard.add(createEvent);
        actionsCard.add(addParticipant);
        actionsCard.add(viewEvents);
        actionsCard.add(viewParticipants);

        row.add(upcomingCard);
        row.add(actionsCard);
        return row;
    }

    private void navigateToEvents(Integer eventId) {
        if (navigation != null) {
            navigation.navigate(NavigationManager.Page.EVENTS);
        }
        if (eventId != null && eventsPanel != null) {
            eventsPanel.selectEventAndOpenDetails(eventId);
        }
    }

    @Override
    public void refreshData() {
        if (disposed) {
            return;
        }
        int sequence = loadSequence.incrementAndGet();
        if (loadWorker != null && !loadWorker.isDone()) {
            loadWorker.cancel(true);
        }
        activeEventsValue.setText("...");
        upcomingEventsValue.setText("...");
        activeParticipantsValue.setText("...");
        eventsMonthValue.setText("...");
        if (dashboardService == null) {
            showLoadError();
            return;
        }
        loadWorker = new SwingWorker<>() {
            @Override
            protected DashboardData doInBackground() {
                return dashboardService.load();
            }

            @Override
            protected void done() {
                if (disposed || sequence != loadSequence.get()) {
                    return;
                }
                try {
                    render(get());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    showLoadError();
                } catch (java.util.concurrent.ExecutionException exception) {
                    LOGGER.log(Level.SEVERE, "Unable to refresh dashboard.", exception.getCause());
                    showLoadError();
                }
            }
        };
        loadWorker.execute();
    }

    private void render(DashboardData data) {
        lastData = data;
        activeEventsValue.setText(Long.toString(data.activeEventCount()));
        upcomingEventsValue.setText(Long.toString(data.upcomingEventCount()));
        activeParticipantsValue.setText(Long.toString(data.activeParticipantCount()));
        eventsMonthValue.setText(Long.toString(data.eventsThisMonth()));

        upcomingPanel.removeAll();
        if (data.upcomingEvents().isEmpty()) {
            JLabel empty = new JLabel("No upcoming events.");
            empty.setBorder(BorderFactory.createEmptyBorder(12, 4, 12, 4));
            upcomingPanel.add(empty);
        } else {
            for (DashboardData.UpcomingEventSummary event : data.upcomingEvents()) {
                JButton entry = new JButton();
                entry.setLayout(new BorderLayout());
                entry.setHorizontalAlignment(javax.swing.SwingConstants.LEFT);
                entry.setText("<html><b>" + escape(event.name()) + "</b><br>"
                        + escape(event.category()) + "  |  "
                        + DATE_FORMAT.format(event.startDateTime()) + "<br>"
                        + escape(event.location()) + "  |  "
                        + event.occupied() + "/" + event.maxParticipants()
                        + "  |  " + event.status() + "</html>");
                entry.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
                entry.addActionListener(action -> navigateToEvents(event.eventId()));
                upcomingPanel.add(entry);
                upcomingPanel.add(javax.swing.Box.createVerticalStrut(6));
            }
        }
        upcomingPanel.revalidate();
        upcomingPanel.repaint();
        renderCharts(data);
    }

    private void renderCharts(DashboardData data) {
        chartsPanel.removeAll();
        DefaultPieDataset<String> pieDataset = new DefaultPieDataset<>();
        data.eventsByCategory().forEach(pieDataset::setValue);
        JFreeChart pie = ChartFactory.createPieChart(
                "Events by Category", pieDataset, true, true, false);
        pie.setBorderVisible(false);
        pie.setBackgroundPaint(themeManager.getCurrentTheme().surface());
        PiePlot<?> piePlot = (PiePlot<?>) pie.getPlot();
        piePlot.setBackgroundPaint(themeManager.getCurrentTheme().surface());
        piePlot.setOutlineVisible(false);
        piePlot.setLabelBackgroundPaint(themeManager.getCurrentTheme().surface());
        piePlot.setLabelPaint(themeManager.getCurrentTheme().primaryText());

        DefaultCategoryDataset barDataset = new DefaultCategoryDataset();
        for (var entry : data.eventsByMonth().entrySet()) {
            YearMonth month = entry.getKey();
            barDataset.addValue(entry.getValue(), "Events",
                    month.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
        }
        JFreeChart bar = ChartFactory.createBarChart(
                "Events per Month", "Month", "Events",
                barDataset, PlotOrientation.VERTICAL, false, true, false);
        bar.setBorderVisible(false);
        bar.setBackgroundPaint(themeManager.getCurrentTheme().surface());
        CategoryPlot barPlot = bar.getCategoryPlot();
        barPlot.setBackgroundPaint(themeManager.getCurrentTheme().surface());
        barPlot.setOutlineVisible(false);
        barPlot.getDomainAxis().setCategoryLabelPositions(
                CategoryLabelPositions.UP_45);
        barPlot.getDomainAxis().setTickLabelPaint(themeManager.getCurrentTheme().secondaryText());
        barPlot.getRangeAxis().setTickLabelPaint(themeManager.getCurrentTheme().secondaryText());

        chartsPanel.add(new ChartPanel(pie));
        chartsPanel.add(new ChartPanel(bar));
        chartsPanel.revalidate();
        chartsPanel.repaint();
    }

    private void showLoadError() {
        activeEventsValue.setText("-");
        upcomingEventsValue.setText("-");
        activeParticipantsValue.setText("-");
        eventsMonthValue.setText("-");
        upcomingPanel.removeAll();
        JLabel error = new JLabel("Could not load dashboard data.");
        upcomingPanel.add(error);
        upcomingPanel.revalidate();
        upcomingPanel.repaint();
        chartsPanel.removeAll();
        chartsPanel.revalidate();
        chartsPanel.repaint();
    }

    private static JLabel loadingLabel() {
        JLabel label = new JLabel("...");
        label.putClientProperty("Evently.textRole", "value");
        return label;
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void applyTheme(Theme theme) {
        setBackground(theme.background());
        applyThemeRecursively(content, theme);
        if (lastData != null) {
            renderCharts(lastData);
        }
    }

    private void applyThemeRecursively(Component component, Theme theme) {
        if (component instanceof JPanel panel) {
            panel.setBackground(theme.background());
        }
        if (component instanceof JLabel label) {
            label.setForeground(theme.primaryText());
        }
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                applyThemeRecursively(child, theme);
            }
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
    }

    @Override
    public void removeNotify() {
        super.removeNotify();
    }

    public void dispose() {
        if (!disposed) {
            disposed = true;
            loadSequence.incrementAndGet();
            if (loadWorker != null && !loadWorker.isDone()) {
                loadWorker.cancel(true);
            }
            DataChangeBus.unregister(dataListener);
            themeManager.removeThemeChangeListener(themeListener);
        }
    }
}
