package com.evently.app;

import com.evently.core.config.AppConfig;
import com.evently.core.config.LogConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.ThemeManager;
import com.evently.auth.LoginScreen;
import com.evently.auth.service.AuthService;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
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
            logStartupFailure("Unable to configure application logging.", exception);
            SwingUtilities.invokeLater(() -> showStartupError(
                    "Evently could not configure logging.\n\nDetails: " + describeStartupFailure(exception)));
            return;
        }

        CountDownLatch startupComplete = new CountDownLatch(1);
        SwingUtilities.invokeLater(() -> {
            try {
                ThemeManager themeManager = new ThemeManager();
                themeManager.installSavedTheme();
                initializeDatabase(themeManager, startupComplete);
            } catch (RuntimeException exception) {
                logStartupFailure("Unable to prepare the application.", exception);
                showStartupError("Evently could not start.\n\nDetails: " + describeStartupFailure(exception));
                startupComplete.countDown();
            }
        });

        try {
            startupComplete.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            logStartupFailure("Waiting for application startup was interrupted.", exception);
        }
    }

    private static void initializeDatabase(ThemeManager themeManager, CountDownLatch startupComplete) {
        SplashScreen splash = new SplashScreen(themeManager);
        splash.updateProgress(5, "Loading application preferences and theme...");
        splash.setVisible(true);
        new SwingWorker<StartupResult, StartupUpdate>() {
            @Override
            protected StartupResult doInBackground() throws Exception {
                long startedAt = System.currentTimeMillis();
                publish(new StartupUpdate(15, "Loading application configuration..."));
                AppConfig config = AppConfig.load();

                publish(new StartupUpdate(35, "Initializing database connection..."));
                Database database = new Database(config);
                database.initialize();

                publish(new StartupUpdate(65, "Initializing authentication state..."));
                AuthService auth = new AuthService(database);
                boolean firstRun = !auth.hasAdministrator();

                publish(new StartupUpdate(85, "Preparing the application interface..."));
                long remaining = StartupTiming.remainingMinimumMillis(
                        startedAt, System.currentTimeMillis());
                if (remaining > 0) {
                    Thread.sleep(remaining);
                }
                publish(new StartupUpdate(100, "Evently is ready."));
                return new StartupResult(database, firstRun);
            }

            @Override
            protected void process(List<StartupUpdate> updates) {
                if (!updates.isEmpty()) {
                    StartupUpdate update = updates.get(updates.size() - 1);
                    splash.updateProgress(update.progress(), update.message());
                }
            }

            @Override
            protected void done() {
                boolean retryScheduled = false;
                try {
                    StartupResult result = get();
                    splash.dispose();
                    showLoginScreen(themeManager, result.database());
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    splash.dispose();
                    logStartupFailure("Database initialization was interrupted.", exception);
                    showStartupError("Evently database initialization was interrupted.\n\nDetails: "
                            + describeStartupFailure(exception));
                } catch (ExecutionException exception) {
                    splash.dispose();
                    logStartupFailure("Unable to initialize the Evently database.", exception);
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    if (showRetryDialog(cause)) {
                        initializeDatabase(themeManager, startupComplete);
                        retryScheduled = true;
                    }
                } catch (RuntimeException exception) {
                    splash.dispose();
                    logStartupFailure("Unable to open the Evently window.", exception);
                    showStartupError("Evently could not open its main window.\n\nDetails: "
                            + describeStartupFailure(exception));
                } finally {
                    if (!retryScheduled) {
                        startupComplete.countDown();
                    }
                }
            }
        }.execute();
    }

    private static void showMainWindow(ThemeManager themeManager) {
        showMainWindow(themeManager, null);
    }

    private static void showMainWindow(ThemeManager themeManager, Database database) {
        MainFrame frame = new MainFrame(themeManager, database);
        frame.setVisible(true);
    }

    private static void showLoginScreen(ThemeManager themeManager, Database database) {
        LoginScreen screen = new LoginScreen(
                themeManager,
                database,
                unused -> showMainWindow(themeManager, database));
        screen.setVisible(true);
    }

    private static boolean showRetryDialog(Throwable exception) {
        String message = "Evently could not complete database startup. Start XAMPP MySQL and retry."
                + "\n\nDetails: " + describeStartupFailure(exception);
        int choice = JOptionPane.showOptionDialog(
                null,
                message,
                "Database startup failed",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.ERROR_MESSAGE,
                null,
                new String[]{"Retry", "Exit"},
                "Retry");
        return choice == 0;
    }

    private static String describeStartupFailure(Throwable exception) {
        if (exception == null) {
            return "No exception details were provided.";
        }

        Throwable rootCause = rootCause(exception);
        String message = rootCause.getMessage();
        return message == null || message.isBlank()
                ? rootCause.toString()
                : rootCause.getClass().getName() + ": " + message;
    }

    private static void logStartupFailure(String context, Throwable exception) {
        if (exception == null) {
            LOGGER.severe(context + " No exception details were provided.");
            return;
        }

        LOGGER.log(Level.SEVERE,
                context + " [" + exception.getClass().getName() + "]: " + exception,
                exception);
        Throwable rootCause = rootCause(exception);
        if (rootCause != exception) {
            LOGGER.log(Level.SEVERE,
                    "Root cause [" + rootCause.getClass().getName() + "]: " + rootCause,
                    rootCause);
        }
    }

    private static Throwable rootCause(Throwable exception) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Throwable cause = exception;
        while (cause.getCause() != null && visited.add(cause)) {
            cause = cause.getCause();
        }
        return cause;
    }

    private static void showStartupError(String message) {
        JOptionPane.showMessageDialog(
                null,
                message,
                "Startup error",
                JOptionPane.ERROR_MESSAGE);
    }

    private record StartupUpdate(int progress, String message) {
    }

    private record StartupResult(Database database, boolean firstRun) {
    }
}
