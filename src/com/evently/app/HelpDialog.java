package com.evently.app;

import com.evently.core.ui.Theme;
import com.evently.core.ui.ThemeManager;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JEditorPane;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.event.HyperlinkEvent;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.util.function.Consumer;

/** In-application instructions for the implemented Evently features. */
public final class HelpDialog extends JDialog {
    private final JEditorPane content = new JEditorPane("text/html", "");
    private final ThemeManager themeManager;
    private final Consumer<Theme> themeListener = this::applyTheme;

    public HelpDialog(Window owner, ThemeManager themeManager) {
        super(owner, "Evently Help", ModalityType.APPLICATION_MODAL);
        this.themeManager = themeManager;
        setSize(760, 620);
        setMinimumSize(new Dimension(620, 420));
        setLocationRelativeTo(owner);
        content.setEditable(false);
        content.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 22));
        content.setText(helpHtml());
        content.setCaretPosition(0);

        JButton close = new JButton("Close");
        close.addActionListener(event -> dispose());
        javax.swing.JPanel buttons = new javax.swing.JPanel(new FlowLayout(FlowLayout.RIGHT));
        buttons.setBorder(BorderFactory.createEmptyBorder(8, 14, 12, 14));
        buttons.add(close);

        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        add(scroll, BorderLayout.CENTER);
        add(buttons, BorderLayout.SOUTH);

        getRootPane().setDefaultButton(close);
        getRootPane().getInputMap(javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW).put(
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeHelp");
        getRootPane().getActionMap().put("closeHelp",
                new javax.swing.AbstractAction() {
                    @Override
                    public void actionPerformed(java.awt.event.ActionEvent event) {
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
        content.setText(helpHtml()
                .replace("<body>", "<body style='color:" + toHex(theme.primaryText())
                        + "; background:" + toHex(theme.surface()) + ";'>"));
        content.setCaretPosition(0);
    }

    private static String toHex(java.awt.Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    private static String helpHtml() {
        return """
                <html><body style='font-family:Inter,Segoe UI,sans-serif;font-size:13px'>
                <h2>Getting Started</h2>
                <p>Evently helps you manage events, participants, registrations, and waitlists.
                Use the sidebar or menu to open Dashboard, Events, Participants, or Calendar.</p>
                <p>To create an event, choose <b>New Event</b> or press <b>Ctrl+N</b>.
                Enter the event details and save. To register participants, open Event Details
                and use <b>Add Participant</b>, or open a participant's <b>Events</b> view.</p>
                <p>A full event asks whether to add the participant to the waiting list.
                When a seat becomes available, the earliest waitlisted participant is promoted.
                Participants can be searched, edited, or archived from Participants.</p>
                <p>The Calendar screen is currently a placeholder and does not yet provide month
                navigation or event creation.</p>

                <h2>Events Management</h2>
                <p>Use the Events screen to create, edit, search, sort, archive, and view events.
                Open an event with a double-click or Enter. The details panel shows capacity,
                registered participants, waitlisted participants, and cancellation history.
                Adding, cancelling, or updating registrations refreshes the event information.</p>

                <h2>Participants Management</h2>
                <p>Use Participants to add or edit participant information and search by name,
                e-mail, phone, or company. Archiving hides an active participant without
                physically deleting their records or registration history.</p>
                <p>The participant <b>Events</b> action shows that participant's registrations.
                It allows eligible event registration, waitlist consent, cancellation, and
                attendance or absence updates.</p>

                <h2>Dashboard</h2>
                <p>The Dashboard shows active and upcoming event counts, active participants,
                and events in the current month. It also shows four upcoming events, events
                by category, events by month, and quick actions for creating records or
                navigating to Events and Participants.</p>

                <h2>Calendar</h2>
                <p>Calendar navigation and event creation from dates are not yet implemented.
                Use Events and the Dashboard until the Calendar screen is completed.</p>
                </body></html>
                """;
    }
}
