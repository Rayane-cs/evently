package com.evently.app;

import com.evently.core.config.AppConfig;
import com.evently.core.config.LogConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.Icons;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import javax.swing.JFrame;
import javax.swing.JButton;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.awt.GridBagLayout;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Starts the Evently desktop application. */
public final class Main {
    private static final Logger LOGGER = Logger.getLogger(Main.class.getName());

    private Main() {
    }

    public static void main(String[] args) {
        try {
            LogConfig.configure();
        } catch (IOException exception) {
            SwingUtilities.invokeLater(() -> showStartupError(
                    "Evently could not configure logging: " + exception.getMessage()));
            return;
        }

        SwingUtilities.invokeLater(() -> {
            ThemeManager themeManager = new ThemeManager();
            themeManager.installSavedTheme();
            initializeDatabase(themeManager);
        });
    }

    private static void initializeDatabase(ThemeManager themeManager) {
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                AppConfig config = AppConfig.load();
                new Database(config).initialize();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    showMainWindow(themeManager);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    LOGGER.log(Level.SEVERE, "Database initialization was interrupted.", exception);
                    showStartupError("Evently database initialization was interrupted.");
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause();
                    LOGGER.log(Level.SEVERE, "Unable to initialize the Evently database.", cause);
                    if (showRetryDialog(cause)) {
                        initializeDatabase(themeManager);
                    }
                }
            }
        }.execute();
    }

    private static void showMainWindow(ThemeManager themeManager) {
        JFrame frame = new JFrame("Evently");
        JButton themeButton = new JButton();
        themeButton.putClientProperty("JButton.buttonType", "roundRect");
        updateThemeButton(themeButton, themeManager.getCurrentTheme());
        themeButton.addActionListener(event -> {
            themeManager.toggleTheme();
            updateThemeButton(themeButton, themeManager.getCurrentTheme());
        });

        JPanel content = new JPanel(new GridBagLayout());
        content.add(themeButton);
        frame.setContentPane(content);
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1280, 800);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private static void updateThemeButton(JButton button, Theme theme) {
        String nextTheme = theme.isDark() ? "light" : "dark";
        button.setText(theme.name() + " Theme");
        button.setToolTipText("Switch to " + nextTheme + " theme");
        button.setIcon(Icons.get(theme.isDark() ? "sun.svg" : "moon.svg").orElse(null));
        button.setBackground(theme.buttonBackground());
        button.setForeground(theme.buttonForeground());
    }

    private static boolean showRetryDialog(Throwable exception) {
        String message = "Could not connect to the Evently database. Start XAMPP MySQL and retry."
                + "\n\nDetails: " + exception.getMessage();
        int choice = JOptionPane.showOptionDialog(
                null,
                message,
                "Database connection failed",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.ERROR_MESSAGE,
                null,
                new String[]{"Retry", "Exit"},
                "Retry");
        return choice == 0;
    }

    private static void showStartupError(String message) {
        JOptionPane.showMessageDialog(
                null,
                message,
                "Startup error",
                JOptionPane.ERROR_MESSAGE);
    }
}
