package com.evently.app;

import com.evently.core.config.AppConfig;
import com.evently.core.config.LogConfig;
import com.evently.core.db.Database;
import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.concurrent.ExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Starts the Evently desktop application. */
public final class Main {
    private static final Logger LOGGER = Logger.getLogger(Main.class.getName());

    private Main() {
    }

    public static void main(String[] args) {
        FlatLightLaf.setup();
        try {
            LogConfig.configure();
        } catch (IOException exception) {
            SwingUtilities.invokeLater(() -> showStartupError(
                    "Evently could not configure logging: " + exception.getMessage()));
            return;
        }

        SwingUtilities.invokeLater(Main::initializeDatabase);
    }

    private static void initializeDatabase() {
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
                    showMainWindow();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    LOGGER.log(Level.SEVERE, "Database initialization was interrupted.", exception);
                    showStartupError("Evently database initialization was interrupted.");
                } catch (ExecutionException exception) {
                    Throwable cause = exception.getCause();
                    LOGGER.log(Level.SEVERE, "Unable to initialize the Evently database.", cause);
                    if (showRetryDialog(cause)) {
                        initializeDatabase();
                    }
                }
            }
        }.execute();
    }

    private static void showMainWindow() {
        JFrame frame = new JFrame("Evently");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1280, 800);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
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
