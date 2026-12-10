package com.evently.auth;

import com.evently.auth.service.AuthResult;
import com.evently.auth.service.AuthService;
import com.evently.core.db.Database;
import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.function.Consumer;

/** Login, organizer sign-up, and first-run administrator setup. */
public final class LoginScreen extends JFrame {
    private final ThemeManager themeManager;
    private final AuthService authService;
    private final Consumer<Database> onAuthenticated;
    private final Database database;
    private final JTextField loginUsername = new JTextField();
    private final JPasswordField loginPassword = new JPasswordField();
    private final JTextField fullName = new JTextField();
    private final JTextField username = new JTextField();
    private final JTextField email = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JPasswordField confirmPassword = new JPasswordField();
    private final JLabel loginError = new JLabel();
    private final JLabel accountError = new JLabel();
    private final JButton loginButton = new JButton("Sign In");
    private final JButton accountButton = new JButton();
    private final CardLayout accountLayout = new CardLayout();
    private final JPanel accountForms = new JPanel(accountLayout);
    private boolean setupMode;
    private boolean operationRunning;

    public LoginScreen(
            ThemeManager themeManager,
            Database database,
            Consumer<Database> onAuthenticated) {
        super("Evently");
        this.themeManager = themeManager;
        this.database = database;
        this.authService = new AuthService(database);
        this.onAuthenticated = onAuthenticated;
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(480, 560);
        setMinimumSize(new Dimension(430, 520));
        setLocationRelativeTo(null);
        buildUi();
        setupMode = !authService.hasAdministrator();
        accountButton.setText(setupMode ? "Create Administrator" : "Create Account");
        accountLayout.show(accountForms, "account");
        themeManager.addThemeChangeListener(this::applyTheme);
        applyTheme(themeManager.getCurrentTheme());
    }

    private void buildUi() {
        JPanel root = new JPanel(new GridBagLayout());
        root.setBorder(BorderFactory.createEmptyBorder(28, 42, 28, 42));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.insets = new Insets(0, 0, 16, 0);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        JLabel title = new JLabel("Evently");
        title.setFont(UIManager.getFont(ThemeManager.PAGE_TITLE_FONT_KEY));
        JLabel subtitle = new JLabel("Sign in to continue");
        subtitle.setFont(UIManager.getFont(ThemeManager.SECONDARY_FONT_KEY));
        JPanel heading = new JPanel(new BorderLayout(0, 4));
        heading.setOpaque(false);
        heading.add(title, BorderLayout.NORTH);
        heading.add(subtitle, BorderLayout.CENTER);
        root.add(heading, gbc);

        gbc.gridy++;
        root.add(loginForm(), gbc);

        gbc.gridy++;
        JButton toggle = new JButton();
        toggle.setText("Create an organizer account");
        toggle.addActionListener(event -> {
            setupMode = false;
            subtitle.setText("Create an organizer account");
            accountLayout.show(accountForms, "account");
            accountForms.setVisible(true);
            toggle.setVisible(false);
        });
        toggle.setVisible(!setupMode);
        root.add(toggle, gbc);

        gbc.gridy++;
        accountForms.add(accountForm(), "account");
        accountForms.setVisible(setupMode);
        root.add(accountForms, gbc);
        setContentPane(root);
        loginUsername.requestFocusInWindow();
    }

    private JPanel loginForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = fieldConstraints();
        gbc.gridy = 0;
        form.add(fieldLabel("Username or e-mail"), gbc);
        gbc.gridy = 1;
        form.add(loginUsername, gbc);
        gbc.gridy = 2;
        form.add(fieldLabel("Password"), gbc);
        gbc.gridy = 3;
        form.add(loginPassword, gbc);
        gbc.gridy = 4;
        JCheckBox show = new JCheckBox("Show password");
        show.addActionListener(event ->
                loginPassword.setEchoChar(show.isSelected() ? (char) 0 : '\u2022'));
        form.add(show, gbc);
        gbc.gridy = 5;
        loginError.setForeground(UIManager.getColor("Evently.error"));
        form.add(loginError, gbc);
        gbc.gridy = 6;
        loginButton.addActionListener(event -> submitLogin());
        loginPassword.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ENTER) {
                    submitLogin();
                }
            }
        });
        form.add(loginButton, gbc);
        return form;
    }

    private JPanel accountForm() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = fieldConstraints();
        String[] labels = {"Full name", "Username", "E-mail", "Password", "Confirm password"};
        JTextField[] fields = {fullName, username, email, password, confirmPassword};
        for (int index = 0; index < labels.length; index++) {
            gbc.gridy = index * 2;
            form.add(fieldLabel(labels[index]), gbc);
            gbc.gridy = index * 2 + 1;
            if (fields[index] instanceof JPasswordField) {
                fields[index].setPreferredSize(new Dimension(0, 36));
            }
            form.add(fields[index], gbc);
        }
        gbc.gridy = 10;
        accountError.setForeground(UIManager.getColor("Evently.error"));
        form.add(accountError, gbc);
        gbc.gridy = 11;
        accountButton.addActionListener(event -> submitAccount());
        form.add(accountButton, gbc);
        return form;
    }

    private GridBagConstraints fieldConstraints() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridx = 0;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(4, 0, 4, 0);
        return gbc;
    }

    private JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UIManager.getFont(ThemeManager.METADATA_FONT_KEY));
        return label;
    }

    private void submitLogin() {
        if (operationRunning) {
            return;
        }
        operationRunning = true;
        loginButton.setEnabled(false);
        loginError.setText("");
        new SwingWorker<AuthResult, Void>() {
            @Override
            protected AuthResult doInBackground() {
                return authService.login(loginUsername.getText(), loginPassword.getPassword());
            }

            @Override
            protected void done() {
                operationRunning = false;
                loginButton.setEnabled(true);
                try {
                    AuthResult result = get();
                    if (result.successful()) {
                        dispose();
                        onAuthenticated.accept(database);
                    } else {
                        loginError.setText(result.message());
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    loginError.setText("Sign-in was interrupted.");
                } catch (java.util.concurrent.ExecutionException exception) {
                    loginError.setText("Could not complete sign-in.");
                }
            }
        }.execute();
    }

    private void submitAccount() {
        if (operationRunning) {
            return;
        }
        if (!new String(password.getPassword()).equals(
                new String(confirmPassword.getPassword()))) {
            accountError.setText("Passwords do not match.");
            return;
        }
        operationRunning = true;
        accountButton.setEnabled(false);
        accountError.setText("");
        new SwingWorker<AuthResult, Void>() {
            @Override
            protected AuthResult doInBackground() {
                if (setupMode) {
                    return authService.registerAdministrator(
                            username.getText(), email.getText(),
                            new String(password.getPassword()), fullName.getText());
                }
                return authService.registerOrganizer(
                        username.getText(), email.getText(),
                        new String(password.getPassword()), fullName.getText());
            }

            @Override
            protected void done() {
                operationRunning = false;
                accountButton.setEnabled(true);
                try {
                    AuthResult result = get();
                    if (result.successful()) {
                        if (setupMode) {
                            Session.login(result.user());
                            dispose();
                            onAuthenticated.accept(database);
                        } else {
                            accountError.setText("Account created. You can now sign in.");
                        }
                    } else {
                        accountError.setText(result.message());
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    accountError.setText("Account setup was interrupted.");
                } catch (java.util.concurrent.ExecutionException exception) {
                    accountError.setText("Could not complete account setup.");
                }
            }
        }.execute();
    }

    private void applyTheme(Theme theme) {
        getContentPane().setBackground(theme.background());
    }
}
