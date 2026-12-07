package com.evently.app;

import com.evently.core.config.AppConfig;
import com.evently.core.config.LogConfig;
import com.evently.core.db.Database;
import com.evently.core.ui.DateTimeComboPicker;
import com.evently.core.ui.Icons;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;
import com.evently.core.ui.ToastManager;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.SwingWorker;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.io.IOException;
import java.time.LocalDateTime;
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
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                AppConfig config = AppConfig.load();
                new Database(config).initialize();
                return null;
            }

            @Override
            protected void done() {
                boolean retryScheduled = false;
                try {
                    get();
                    showMainWindow(themeManager);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    logStartupFailure("Database initialization was interrupted.", exception);
                    showStartupError("Evently database initialization was interrupted.\n\nDetails: "
                            + describeStartupFailure(exception));
                } catch (ExecutionException exception) {
                    logStartupFailure("Unable to initialize the Evently database.", exception);
                    Throwable cause = exception.getCause() == null ? exception : exception.getCause();
                    if (showRetryDialog(cause)) {
                        initializeDatabase(themeManager, startupComplete);
                        retryScheduled = true;
                    }
                } catch (RuntimeException exception) {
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
        JFrame frame = new JFrame("Evently");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        frame.setSize(1280, 800);
        frame.setLocationRelativeTo(null);

        // Main content with tabs for demonstration
        JTabbedPane tabbedPane = new JTabbedPane();

        // Tab 1: Toast Demo
        JPanel toastPanel = createToastDemoPanel(frame, themeManager);
        tabbedPane.addTab("Toast Demo", toastPanel);

        // Tab 2: DateTime Picker Demo
        JPanel dateTimePanel = createDateTimeDemoPanel(frame, themeManager);
        tabbedPane.addTab("DateTime Picker Demo", dateTimePanel);

        // Tab 3: Theme Toggle (original)
        JPanel themePanel = createThemePanel(themeManager);
        tabbedPane.addTab("Theme", themePanel);

        frame.setContentPane(tabbedPane);
        frame.setVisible(true);
    }

    private static JPanel createThemePanel(ThemeManager themeManager) {
        JPanel panel = new JPanel(new GridBagLayout());
        JButton themeButton = new JButton();
        themeButton.putClientProperty("JButton.buttonType", "roundRect");
        updateThemeButton(themeButton, themeManager.getCurrentTheme());
        themeButton.addActionListener(event -> {
            themeManager.toggleTheme();
            updateThemeButton(themeButton, themeManager.getCurrentTheme());
        });
        panel.add(themeButton);
        return panel;
    }

    private static JPanel createToastDemoPanel(Window parent, ThemeManager themeManager) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(20, 20, 20, 20));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1;

        JLabel title = new JLabel("Toast Notifications Demo");
        title.setFont(javax.swing.UIManager.getFont("Evently.pageTitleFont"));
        title.setForeground(javax.swing.UIManager.getColor("Evently.primaryText"));
        panel.add(title, gbc);

        gbc.gridy++;
        JLabel desc = new JLabel("Click buttons to show different toast types. Multiple toasts stack automatically.");
        desc.setFont(javax.swing.UIManager.getFont("Evently.bodyFont"));
        desc.setForeground(javax.swing.UIManager.getColor("Evently.secondaryText"));
        panel.add(desc, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(16, 8, 8, 8);
        JPanel buttonPanel = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 12, 8));
        buttonPanel.setOpaque(false);

        JButton successBtn = new JButton("Show SUCCESS");
        successBtn.addActionListener(e -> ToastManager.show(parent, ToastManager.ToastType.SUCCESS, "Operation completed successfully!"));
        buttonPanel.add(successBtn);

        JButton errorBtn = new JButton("Show ERROR");
        errorBtn.addActionListener(e -> ToastManager.show(parent, ToastManager.ToastType.ERROR, "Failed to connect to the database."));
        buttonPanel.add(errorBtn);

        JButton warningBtn = new JButton("Show WARNING");
        warningBtn.addActionListener(e -> ToastManager.show(parent, ToastManager.ToastType.WARNING, "This event is full. Added to waiting list."));
        buttonPanel.add(warningBtn);

        JButton infoBtn = new JButton("Show INFO");
        infoBtn.addActionListener(e -> ToastManager.show(parent, ToastManager.ToastType.INFO, "New version available. Click to update."));
        buttonPanel.add(infoBtn);

        JButton multiBtn = new JButton("Show Multiple");
        multiBtn.addActionListener(e -> {
            ToastManager.show(parent, ToastManager.ToastType.SUCCESS, "First notification");
            ToastManager.show(parent, ToastManager.ToastType.INFO, "Second notification");
            ToastManager.show(parent, ToastManager.ToastType.WARNING, "Third notification");
            ToastManager.show(parent, ToastManager.ToastType.ERROR, "Fourth notification");
        });
        buttonPanel.add(multiBtn);

        panel.add(buttonPanel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(24, 8, 8, 8);
        JLabel themeNote = new JLabel("Switch themes using the Theme tab to see toast adaptation.");
        themeNote.setFont(javax.swing.UIManager.getFont("Evently.metadataFont"));
        themeNote.setForeground(javax.swing.UIManager.getColor("Evently.mutedText"));
        panel.add(themeNote, gbc);

        return panel;
    }

    private static JPanel createDateTimeDemoPanel(Window parent, ThemeManager themeManager) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(javax.swing.BorderFactory.createEmptyBorder(20, 20, 20, 20));

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(8, 8, 8, 8);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 1;

        JLabel title = new JLabel("DateTimeComboPicker Demo");
        title.setFont(javax.swing.UIManager.getFont("Evently.pageTitleFont"));
        title.setForeground(javax.swing.UIManager.getColor("Evently.primaryText"));
        panel.add(title, gbc);

        gbc.gridy++;
        JLabel desc = new JLabel("Select date and time using the combo boxes below. Try leap years and minimum date validation.");
        desc.setFont(javax.swing.UIManager.getFont("Evently.bodyFont"));
        desc.setForeground(javax.swing.UIManager.getColor("Evently.secondaryText"));
        panel.add(desc, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(16, 8, 8, 8);
        DateTimeComboPicker picker = new DateTimeComboPicker();
        panel.add(picker, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(16, 8, 8, 8);
        JPanel controlPanel = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEFT, 12, 8));
        controlPanel.setOpaque(false);

        JButton currentBtn = new JButton("Set to Now");
        currentBtn.addActionListener(e -> picker.setDateTime(LocalDateTime.now()));
        controlPanel.add(currentBtn);

        JButton leapYearBtn = new JButton("Test Leap Year (Feb 29, 2024)");
        leapYearBtn.addActionListener(e -> picker.setDateTime(LocalDateTime.of(2024, 2, 29, 12, 0)));
        controlPanel.add(leapYearBtn);

        JButton nonLeapBtn = new JButton("Test Non-Leap (Feb 28, 2023)");
        nonLeapBtn.addActionListener(e -> picker.setDateTime(LocalDateTime.of(2023, 2, 28, 12, 0)));
        controlPanel.add(nonLeapBtn);

        JButton minDateBtn = new JButton("Set Minimum to Tomorrow");
        minDateBtn.addActionListener(e -> {
            LocalDateTime tomorrow = LocalDateTime.now().plusDays(1).withHour(0).withMinute(0);
            picker.setMinimum(tomorrow);
            ToastManager.show(parent, ToastManager.ToastType.INFO, "Minimum date set to " + tomorrow.toLocalDate());
        });
        controlPanel.add(minDateBtn);

        JButton clearMinBtn = new JButton("Clear Minimum");
        clearMinBtn.addActionListener(e -> {
            picker.setMinimum(null);
            ToastManager.show(parent, ToastManager.ToastType.INFO, "Minimum date cleared");
        });
        controlPanel.add(clearMinBtn);

        JButton validateBtn = new JButton("Validate Selection");
        validateBtn.addActionListener(e -> {
            if (picker.isValid()) {
                ToastManager.show(parent, ToastManager.ToastType.SUCCESS, "Valid: " + picker.getDateTime());
            } else {
                List<String> errors = picker.getValidationErrors();
                ToastManager.show(parent, ToastManager.ToastType.ERROR, "Invalid: " + String.join(", ", errors));
            }
        });
        controlPanel.add(validateBtn);

        JButton getValueBtn = new JButton("Get Value");
        getValueBtn.addActionListener(e -> {
            LocalDateTime value = picker.getDateTime();
            ToastManager.show(parent, ToastManager.ToastType.INFO, "Current value: " + value);
        });
        controlPanel.add(getValueBtn);

        panel.add(controlPanel, gbc);

        gbc.gridy++;
        gbc.insets = new Insets(24, 8, 8, 8);
        JLabel themeNote = new JLabel("Switch themes using the Theme tab to see picker adaptation.");
        themeNote.setFont(javax.swing.UIManager.getFont("Evently.metadataFont"));
        themeNote.setForeground(javax.swing.UIManager.getColor("Evently.mutedText"));
        panel.add(themeNote, gbc);

        return panel;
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
}
