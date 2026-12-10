package com.evently.app;

import com.evently.calendar.CalendarPanel;
import com.evently.core.ui.ThemeManager;
import com.evently.dashboard.DashboardPanel;
import com.evently.event.EventsPanel;
import com.evently.participant.ParticipantsPanel;
import com.evently.core.db.Database;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** Permanent Evently application window and shell composition. */
public final class MainFrame extends JFrame {
    private final ThemeManager themeManager;
    private final NavigationManager navigationManager;
    private final AppActions appActions;
    private final Sidebar sidebar;

    public MainFrame(ThemeManager themeManager) {
        this(themeManager, null);
    }

    public MainFrame(ThemeManager themeManager, Database database) {
        super("Evently");
        this.themeManager = themeManager;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1000, 650));
        setSize(1280, 800);
        setLocationRelativeTo(null);

        CardLayout cardLayout = new CardLayout();
        JPanel content = new JPanel(cardLayout);
        content.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
        content.setBackground(UIManager.getColor("Evently.background"));

        navigationManager = new NavigationManager(cardLayout, content);
        EventsPanel eventsPanel = new EventsPanel(themeManager);
        ParticipantsPanel participantsPanel = new ParticipantsPanel(themeManager);
        DashboardPanel dashboardPanel = new DashboardPanel(
                themeManager, navigationManager, eventsPanel, participantsPanel);
        navigationManager.register(NavigationManager.Page.DASHBOARD, dashboardPanel);
        navigationManager.register(NavigationManager.Page.EVENTS, eventsPanel);
        navigationManager.register(NavigationManager.Page.PARTICIPANTS, participantsPanel);
        navigationManager.register(NavigationManager.Page.CALENDAR, new CalendarPanel(themeManager));

        appActions = new AppActions(
                this, themeManager, navigationManager, eventsPanel, participantsPanel,
                () -> {
                    dispose();
                    if (database != null) {
                        new com.evently.auth.LoginScreen(
                                themeManager, database,
                                unused -> new MainFrame(themeManager, database).setVisible(true)
                        ).setVisible(true);
                    }
                });
        participantsPanel.setNewParticipantAction(appActions.newParticipantAction);
        participantsPanel.setRefreshAction(appActions.refreshAction);
        sidebar = new Sidebar(appActions, themeManager);
        navigationManager.setSidebar(sidebar);

        setJMenuBar(createMenuBar());
        appActions.registerShortcuts();

        JPanel statusBar = new JPanel(new BorderLayout());
        statusBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Evently.border")),
                BorderFactory.createEmptyBorder(6, 12, 6, 12)));
        statusBar.setBackground(UIManager.getColor("Evently.surface"));
        JLabel status = new JLabel("Database connected");
        status.setFont(UIManager.getFont("Evently.metadataFont"));
        status.setForeground(UIManager.getColor("Evently.success"));
        statusBar.add(status, BorderLayout.WEST);

        themeManager.addThemeChangeListener(theme -> {
            content.setBackground(theme.background());
            statusBar.setBackground(theme.surface());
            statusBar.setBorder(javax.swing.BorderFactory.createCompoundBorder(
                    javax.swing.BorderFactory.createMatteBorder(1, 0, 0, 0, theme.border()),
                    javax.swing.BorderFactory.createEmptyBorder(6, 12, 6, 12)));
            status.setForeground(theme.success());
        });

        JPanel root = new JPanel(new BorderLayout());
        root.add(sidebar, BorderLayout.WEST);
        root.add(content, BorderLayout.CENTER);
        root.add(statusBar, BorderLayout.SOUTH);
        setContentPane(root);

        navigationManager.navigate(NavigationManager.Page.DASHBOARD);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                dashboardPanel.dispose();
            }
        });
    }

    private JMenuBar createMenuBar() {
        JMenuBar menuBar = new JMenuBar();

        JMenu fileMenu = new JMenu("File");
        fileMenu.setMnemonic('F');
        fileMenu.add(new JMenuItem(appActions.newEventAction));
        fileMenu.add(new JMenuItem(appActions.newParticipantAction));
        fileMenu.add(new JMenuItem(appActions.saveAction));
        fileMenu.addSeparator();
        fileMenu.add(new JMenuItem(appActions.exitAction));

        JMenu editMenu = new JMenu("Edit");
        editMenu.setMnemonic('E');
        editMenu.add(new JMenuItem(appActions.editEventAction));
        editMenu.add(new JMenuItem(appActions.archiveEventAction));
        editMenu.addSeparator();
        editMenu.add(new JMenuItem(appActions.findAction));

        JMenu viewMenu = new JMenu("View");
        viewMenu.setMnemonic('V');
        viewMenu.add(new JMenuItem(appActions.dashboardAction));
        viewMenu.add(new JMenuItem(appActions.eventsAction));
        viewMenu.add(new JMenuItem(appActions.participantsAction));
        viewMenu.add(new JMenuItem(appActions.calendarAction));
        viewMenu.addSeparator();
        viewMenu.add(new JMenuItem(appActions.themeAction));
        viewMenu.add(new JMenuItem(appActions.refreshAction));

        JMenu helpMenu = new JMenu("Help");
        helpMenu.setMnemonic('H');
        helpMenu.add(new JMenuItem(appActions.helpAction));
        helpMenu.add(new JMenuItem(appActions.shortcutsAction));
        helpMenu.add(new JMenuItem(appActions.aboutAction));

        menuBar.add(fileMenu);
        menuBar.add(editMenu);
        menuBar.add(viewMenu);
        menuBar.add(helpMenu);
        return menuBar;
    }
}
