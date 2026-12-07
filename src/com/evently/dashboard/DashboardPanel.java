package com.evently.dashboard;

import com.evently.core.ui.Refreshable;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.Theme;

import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.GridBagLayout;
import java.awt.GridBagConstraints;
import java.awt.Component;
import javax.swing.UIManager;

/** Dashboard placeholder for the application shell. */
public final class DashboardPanel extends JPanel implements Refreshable {
    private final JPanel content;

    public DashboardPanel(ThemeManager themeManager) {
        super(new BorderLayout());
        content = new JPanel(new GridBagLayout());
        content.setOpaque(false);
        GridBagConstraints constraints = new GridBagConstraints();

        JLabel title = new JLabel("Dashboard");
        title.setFont(UIManager.getFont("Evently.pageTitleFont"));
        title.setForeground(UIManager.getColor("Evently.primaryText"));
        title.putClientProperty("Evently.textRole", "title");
        constraints.gridy = 0;
        content.add(title, constraints);

        JLabel placeholder = new JLabel("Dashboard content will be implemented in the next step.");
        placeholder.setFont(UIManager.getFont("Evently.secondaryFont"));
        placeholder.setForeground(UIManager.getColor("Evently.secondaryText"));
        placeholder.putClientProperty("Evently.textRole", "secondary");
        constraints.gridy = 1;
        content.add(placeholder, constraints);

        add(content, BorderLayout.CENTER);
        themeManager.addThemeChangeListener(this::applyTheme);
    }

    private void applyTheme(Theme theme) {
        setBackground(theme.background());
        content.setBackground(theme.background());
        for (Component component : content.getComponents()) {
            if (component instanceof JLabel label) {
                String role = (String) label.getClientProperty("Evently.textRole");
                label.setForeground("title".equals(role) ? theme.primaryText() : theme.secondaryText());
            }
        }
    }

    @Override
    public void refreshData() {
    }
}
