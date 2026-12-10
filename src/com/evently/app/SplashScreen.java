package com.evently.app;

import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;

import javax.swing.BorderFactory;
import javax.swing.JProgressBar;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JWindow;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.GridLayout;

/** Startup window that reports real application initialization progress. */
public final class SplashScreen extends JWindow {
    private final JLabel status = new JLabel("Starting Evently...");
    private final JProgressBar progress = new JProgressBar(0, 100);

    public SplashScreen(ThemeManager themeManager) {
        JPanel content = new JPanel(new BorderLayout(0, 18));
        Theme theme = themeManager.getCurrentTheme();
        content.setBackground(theme.background());
        content.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(theme.border()),
                BorderFactory.createEmptyBorder(30, 36, 24, 36)));

        JPanel heading = new JPanel(new GridLayout(2, 1, 0, 6));
        heading.setOpaque(false);
        JLabel title = new JLabel("Evently");
        title.setFont(UIManager.getFont(ThemeManager.PAGE_TITLE_FONT_KEY));
        title.setForeground(theme.primaryText());
        JLabel tagline = new JLabel("Plan. Register. Manage.");
        tagline.setFont(UIManager.getFont(ThemeManager.SECONDARY_FONT_KEY));
        tagline.setForeground(theme.secondaryText());
        heading.add(title);
        heading.add(tagline);

        status.setFont(UIManager.getFont(ThemeManager.METADATA_FONT_KEY));
        status.setForeground(theme.secondaryText());
        progress.setStringPainted(true);
        progress.setString("0%");
        progress.setPreferredSize(new Dimension(320, 18));
        progress.setBorderPainted(false);

        JPanel footer = new JPanel(new BorderLayout(0, 8));
        footer.setOpaque(false);
        footer.add(status, BorderLayout.NORTH);
        footer.add(progress, BorderLayout.CENTER);
        content.add(heading, BorderLayout.NORTH);
        content.add(footer, BorderLayout.SOUTH);
        setContentPane(content);
        setSize(420, 210);
        setLocationRelativeTo(null);
    }

    public void updateProgress(int value, String message) {
        progress.setValue(Math.max(0, Math.min(100, value)));
        progress.setString(value + "%");
        status.setText(message);
    }
}
