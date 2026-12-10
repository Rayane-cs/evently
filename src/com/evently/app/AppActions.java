package com.evently.app;

import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import com.evently.core.ui.ToastManager.ToastType;
import com.evently.event.EventsPanel;
import com.evently.participant.ParticipantsPanel;

import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowEvent;
import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;

/** Reusable application actions shared by the menu, sidebar, and shortcuts. */
public final class AppActions {
    private final JFrame frame;
    private final ThemeManager themeManager;
    private final NavigationManager navigation;
    private final EventsPanel eventsPanel;
    private final ParticipantsPanel participantsPanel;

    public final Action dashboardAction;
    public final Action eventsAction;
    public final Action participantsAction;
    public final Action newEventAction;
    public final Action newParticipantAction;
    public final Action editEventAction;
    public final Action archiveEventAction;
    public final Action calendarAction;
    public final Action themeAction;
    public final Action refreshAction;
    public final Action findAction;
    public final Action exitAction;
    public final Action saveAction;
    public final Action helpAction;
    public final Action shortcutsAction;
    public final Action aboutAction;
    public final Action logoutAction;

    public AppActions(JFrame frame, ThemeManager themeManager, NavigationManager navigation,
                      EventsPanel eventsPanel, ParticipantsPanel participantsPanel) {
        this(frame, themeManager, navigation, eventsPanel, participantsPanel, () -> { });
    }

    public AppActions(JFrame frame, ThemeManager themeManager, NavigationManager navigation,
                      EventsPanel eventsPanel, ParticipantsPanel participantsPanel,
                      Runnable logoutAction) {
        this.frame = frame;
        this.themeManager = themeManager;
        this.navigation = navigation;
        this.eventsPanel = eventsPanel;
        this.participantsPanel = participantsPanel;

        dashboardAction = navigationAction("Dashboard", NavigationManager.Page.DASHBOARD);
        dashboardAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_1, KeyEvent.CTRL_DOWN_MASK));
        dashboardAction.putValue(Action.MNEMONIC_KEY, KeyEvent.VK_D);

        eventsAction = navigationAction("Events", NavigationManager.Page.EVENTS);
        eventsAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_2, KeyEvent.CTRL_DOWN_MASK));

        participantsAction = navigationAction("Participants", NavigationManager.Page.PARTICIPANTS);
        participantsAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_3, KeyEvent.CTRL_DOWN_MASK));

        newEventAction = new AbstractAction("New Event") {
            @Override
            public void actionPerformed(ActionEvent event) {
                navigation.navigate(NavigationManager.Page.EVENTS);
                eventsPanel.openCreateDialog();
            }
        };
        newEventAction.putValue(Action.ACCELERATOR_KEY,
                KeyStroke.getKeyStroke(KeyEvent.VK_N, KeyEvent.CTRL_DOWN_MASK));

        newParticipantAction = new AbstractAction("Add Participant") {
            @Override
            public void actionPerformed(ActionEvent event) {
                navigation.navigate(NavigationManager.Page.PARTICIPANTS);
                participantsPanel.openCreateDialog();
            }
        };
        newParticipantAction.putValue(Action.ACCELERATOR_KEY,
                KeyStroke.getKeyStroke(KeyEvent.VK_N,
                        KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK));

        editEventAction = new AbstractAction("Edit Event") {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (navigation.getActivePage() == NavigationManager.Page.EVENTS
                        && (event.getSource() instanceof JMenuItem
                        || eventsPanel.isEventActionFocused())) {
                    eventsPanel.editSelectedEvent();
                }
            }
        };
        editEventAction.putValue(Action.ACCELERATOR_KEY,
                KeyStroke.getKeyStroke(KeyEvent.VK_E, KeyEvent.CTRL_DOWN_MASK));

        archiveEventAction = new AbstractAction("Delete Event") {
            @Override
            public void actionPerformed(ActionEvent event) {
                if (navigation.getActivePage() == NavigationManager.Page.EVENTS
                        && (event.getSource() instanceof JMenuItem
                        || eventsPanel.isEventActionFocused())) {
                    eventsPanel.archiveSelectedEvent();
                }
            }
        };
        archiveEventAction.putValue(Action.ACCELERATOR_KEY,
                KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0));

        calendarAction = navigationAction("Calendar", NavigationManager.Page.CALENDAR);
        calendarAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_4, KeyEvent.CTRL_DOWN_MASK));

        themeAction = new AbstractAction("Toggle Theme") {
            @Override
            public void actionPerformed(ActionEvent event) {
                themeManager.toggleTheme();
            }
        };
        themeAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_T,
                KeyEvent.CTRL_DOWN_MASK));

        refreshAction = new AbstractAction("Refresh") {
            @Override
            public void actionPerformed(ActionEvent event) {
                navigation.refreshCurrentPage();
            }
        };
        refreshAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0));

        findAction = new AbstractAction("Find") {
            @Override
            public void actionPerformed(ActionEvent event) {
                switch (navigation.getActivePage()) {
                    case EVENTS -> eventsPanel.focusSearch();
                    case PARTICIPANTS -> participantsPanel.focusSearch();
                    default -> {
                    }
                }
            }
        };
        findAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_F,
                KeyEvent.CTRL_DOWN_MASK));

        exitAction = new AbstractAction("Exit") {
            @Override
            public void actionPerformed(ActionEvent event) {
                frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
            }
        };
        exitAction.putValue(Action.ACCELERATOR_KEY, KeyStroke.getKeyStroke(KeyEvent.VK_Q, KeyEvent.CTRL_DOWN_MASK));

        saveAction = new AbstractAction("Save") {
            @Override
            public void actionPerformed(ActionEvent event) {
                ToastManager.show(frame, ToastType.INFO, "Nothing to save.");
            }
        };
        saveAction.putValue(Action.ACCELERATOR_KEY,
                KeyStroke.getKeyStroke(KeyEvent.VK_S, KeyEvent.CTRL_DOWN_MASK));

        helpAction = new AbstractAction("Help / Instructions") {
            @Override
            public void actionPerformed(ActionEvent event) {
                new HelpDialog(frame, themeManager).setVisible(true);
            }
        };
        helpAction.putValue(Action.ACCELERATOR_KEY,
                KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0));

        shortcutsAction = new AbstractAction("Keyboard Shortcuts") {
            @Override
            public void actionPerformed(ActionEvent event) {
                new KeyboardShortcutsDialog(frame, themeManager).setVisible(true);
            }
        };

        aboutAction = new AbstractAction("About Evently") {
            @Override
            public void actionPerformed(ActionEvent event) {
                new AboutDialog(frame, themeManager).setVisible(true);
            }
        };
        this.logoutAction = new AbstractAction("Logout") {
            @Override
            public void actionPerformed(ActionEvent event) {
                int choice = javax.swing.JOptionPane.showConfirmDialog(
                        frame,
                        "Log out of Evently?",
                        "Logout",
                        javax.swing.JOptionPane.YES_NO_OPTION,
                        javax.swing.JOptionPane.QUESTION_MESSAGE);
                if (choice == javax.swing.JOptionPane.YES_OPTION) {
                    com.evently.auth.Session.logout();
                    logoutAction.run();
                }
            }
        };
    }

    private Action navigationAction(String name, NavigationManager.Page page) {
        return new AbstractAction(name) {
            @Override
            public void actionPerformed(ActionEvent event) {
                navigation.navigate(page);
            }
        };
    }

    public void registerShortcuts() {
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_1, KeyEvent.CTRL_DOWN_MASK), "dashboard", dashboardAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_2, KeyEvent.CTRL_DOWN_MASK), "events", eventsAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_3, KeyEvent.CTRL_DOWN_MASK), "participants", participantsAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_4, KeyEvent.CTRL_DOWN_MASK), "calendar", calendarAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_N,
                KeyEvent.CTRL_DOWN_MASK),
                "newEvent", newEventAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_N,
                KeyEvent.CTRL_DOWN_MASK | KeyEvent.SHIFT_DOWN_MASK),
                "newParticipant", newParticipantAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_S, KeyEvent.CTRL_DOWN_MASK),
                "save", saveAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_F, KeyEvent.CTRL_DOWN_MASK), "find", findAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_E, KeyEvent.CTRL_DOWN_MASK),
                "editEvent", editEventAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_DELETE, 0),
                "archiveEvent", archiveEventAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), "refresh", refreshAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_Q, KeyEvent.CTRL_DOWN_MASK), "exit", exitAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_T,
                        KeyEvent.CTRL_DOWN_MASK),
                "toggleTheme", themeAction);
        registerKey(KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0),
                "help", helpAction);
    }

    private void registerKey(KeyStroke keyStroke, String name, Action action) {
        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(keyStroke, name);
        frame.getRootPane().getActionMap().put(name, action);
    }
}
