package com.evently.app;

import com.evently.core.ui.Icons;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.auth.Session;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.EnumMap;
import java.util.Map;
import javax.swing.BoxLayout;

/** Permanent application sidebar and theme toggle. */
public final class Sidebar extends JPanel {
    private final ThemeManager themeManager;
    private final Map<NavigationManager.Page, JButton> navigationButtons = new EnumMap<>(NavigationManager.Page.class);
    private final JButton themeButton = new JButton();
    private NavigationManager.Page activePage = NavigationManager.Page.DASHBOARD;
    private Theme theme;

    public Sidebar(AppActions actions, ThemeManager themeManager) {
        super(new BorderLayout());
        this.themeManager = themeManager;
        setPreferredSize(new Dimension(220, 0));
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UIManager.getColor("Evently.border")));

        JPanel top = new JPanel(new BorderLayout());
        top.setBorder(BorderFactory.createEmptyBorder(20, 20, 18, 20));
        top.setOpaque(false);

        JLabel wordmark = new JLabel("Evently");
        wordmark.setFont(UIManager.getFont("Evently.pageTitleFont"));
        wordmark.setForeground(UIManager.getColor("Evently.primaryText"));
        top.add(wordmark, BorderLayout.WEST);
        add(top, BorderLayout.NORTH);

        JPanel navigation = new JPanel(new GridLayout(4, 1, 8, 8));
        navigation.setOpaque(false);
        navigation.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));

        navigationButtons.put(NavigationManager.Page.DASHBOARD,
                createNavigationButton("Dashboard", "layout-dashboard.svg", actions.dashboardAction));
        navigationButtons.put(NavigationManager.Page.EVENTS,
                createNavigationButton("Events", "calendar.svg", actions.eventsAction));
        navigationButtons.put(NavigationManager.Page.PARTICIPANTS,
                createNavigationButton("Participants", "users.svg", actions.participantsAction));
        navigationButtons.put(NavigationManager.Page.CALENDAR,
                createNavigationButton("Calendar", "calendar.svg", actions.calendarAction));

        navigationButtons.values().forEach(navigation::add);
        add(navigation, BorderLayout.CENTER);

        JPanel bottom = new JPanel();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.setOpaque(false);
        bottom.setBorder(BorderFactory.createEmptyBorder(8, 12, 12, 12));
        Session.current().ifPresent(user -> {
            JLabel identity = new JLabel(user.fullName());
            identity.setFont(UIManager.getFont("Evently.metadataFont"));
            bottom.add(identity);
            JLabel role = new JLabel(user.role().name());
            role.setFont(UIManager.getFont("Evently.metadataFont"));
            bottom.add(role);
            bottom.add(javax.swing.Box.createVerticalStrut(8));
        });
        themeButton.setAction(actions.themeAction);
        themeButton.putClientProperty("JButton.buttonType", "roundRect");
        themeButton.setMargin(new Insets(8, 10, 8, 10));
        bottom.add(themeButton);
        JButton logoutButton = new JButton(actions.logoutAction);
        logoutButton.putClientProperty("JButton.buttonType", "roundRect");
        bottom.add(javax.swing.Box.createVerticalStrut(6));
        bottom.add(logoutButton);
        add(bottom, BorderLayout.SOUTH);

        themeManager.addThemeChangeListener(this::applyTheme);
    }

    private JButton createNavigationButton(String label, String iconName, javax.swing.Action action) {
        JButton button = new JButton(action);
        button.setIcon(Icons.get(iconName).orElse(null));
        button.setHorizontalAlignment(JButton.LEFT);
        button.setMargin(new Insets(10, 12, 10, 12));
        button.setBorderPainted(false);
        button.setContentAreaFilled(true);
        button.setFocusPainted(false);
        button.putClientProperty("JButton.buttonType", "roundRect");

        button.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseEntered(MouseEvent event) {
                if (getNavigationPage(button) != activePage) {
                    button.setBackground(theme.hoverBackground());
                }
            }

            @Override
            public void mouseExited(MouseEvent event) {
                applyNavigationState(getNavigationPage(button), button);
            }
        });
        return button;
    }

    private NavigationManager.Page getNavigationPage(JButton button) {
        for (Map.Entry<NavigationManager.Page, JButton> entry : navigationButtons.entrySet()) {
            if (entry.getValue() == button) {
                return entry.getKey();
            }
        }
        return activePage;
    }

    public void setActivePage(NavigationManager.Page page) {
        activePage = page;
        if (theme == null) {
            return;
        }
        navigationButtons.forEach(this::applyNavigationState);
    }

    private void applyNavigationState(NavigationManager.Page page, JButton button) {
        if (theme == null) {
            return;
        }
        boolean active = page == activePage;
        button.setBackground(active ? theme.selectedBackground() : theme.surface());
        button.setForeground(active ? theme.primary() : theme.primaryText());
    }

    private void applyTheme(Theme newTheme) {
        theme = newTheme;
        setBackground(newTheme.surface());
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, newTheme.border()));
        navigationButtons.forEach(this::applyNavigationState);

        themeButton.setText(newTheme.isDark() ? "Light Theme" : "Dark Theme");
        themeButton.setToolTipText(newTheme.isDark() ? "Switch to light theme" : "Switch to dark theme");
        themeButton.setIcon(Icons.get(newTheme.isDark() ? "sun.svg" : "moon.svg").orElse(null));
        themeButton.setBackground(newTheme.buttonBackground());
        themeButton.setForeground(newTheme.buttonForeground());
    }
}
