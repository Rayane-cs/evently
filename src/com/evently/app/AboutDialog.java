package com.evently.app;

import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Properties;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Application identity and technology information. */
public final class AboutDialog extends JDialog {
    private static final Logger LOGGER = Logger.getLogger(AboutDialog.class.getName());
    private final JEditorPane content = new JEditorPane("text/html", "");
    private final ThemeManager themeManager;
    private final Consumer<Theme> themeListener = this::applyTheme;

    public AboutDialog(Window owner, ThemeManager themeManager) {
        super(owner, "About Evently", ModalityType.APPLICATION_MODAL);
        this.themeManager = themeManager;
        setSize(560, 430);
        setMinimumSize(new Dimension(460, 340));
        setLocationRelativeTo(owner);
        content.setEditable(false);
        content.setContentType("text/html");
        content.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));

        JButton close = new JButton("Close");
        close.addActionListener(event -> dispose());
        JButton repository = new JButton("Open Repository");
        repository.addActionListener(event -> openRepository());
        javax.swing.JPanel buttons = new javax.swing.JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 14, 12, 14));
        buttons.add(repository);
        buttons.add(close);

        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        add(scroll, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);
        getRootPane().setDefaultButton(close);
        getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeAbout");
        getRootPane().getActionMap().put("closeAbout", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dispose();
            }
        });
        themeManager.addThemeChangeListener(themeListener);
        applyTheme(themeManager.getCurrentTheme());
    }

    @Override
    public void dispose() {
        themeManager.removeThemeChangeListener(themeListener);
        super.dispose();
    }

    private void applyTheme(Theme theme) {
        getContentPane().setBackground(theme.background());
        content.setBackground(theme.surface());
        content.setForeground(theme.primaryText());
        content.setText("""
                <html><body style='font-family:Inter,Segoe UI,sans-serif;font-size:13px;color:%s;background:%s'>
                <h1>Evently</h1>
                <p>A multi-user desktop event planner for managing events, participants,
                registrations, waiting lists, and event information.</p>
                <p><b>Version:</b> %s</p>
                <p><b>Technology:</b> Java 21, Swing, Apache Ant, Apache Ivy, FlatLaf,
                MariaDB, Flyway, JFreeChart</p>
                <p><b>License:</b> Not specified in the project configuration.</p>
                <p><b>Copyright:</b> Not specified.</p>
                </body></html>
                """.formatted(hex(theme.primaryText()), hex(theme.surface()), applicationVersion()));
        content.setCaretPosition(0);
    }

    private static String applicationVersion() {
        Properties properties = new Properties();
        try (InputStream input = AboutDialog.class.getResourceAsStream("/app.properties")) {
            if (input != null) {
                properties.load(input);
            }
        } catch (IOException exception) {
            LOGGER.log(Level.WARNING,
                    "Unable to read app.properties; using the documented default version.", exception);
        }
        return properties.getProperty("app.version", "1.0");
    }

    private void openRepository() {
        if (!Desktop.isDesktopSupported()
                || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            return;
        }
        try {
            Desktop.getDesktop().browse(URI.create("https://github.com/Rayane-cs/evently"));
        } catch (IOException | IllegalArgumentException exception) {
            LOGGER.log(Level.WARNING, "Unable to open the Evently repository.", exception);
        }
    }

    private static String hex(java.awt.Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }
}
