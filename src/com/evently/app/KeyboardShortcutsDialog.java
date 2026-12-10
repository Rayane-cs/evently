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
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.function.Consumer;

/** Read-only list of all implemented application shortcuts. */
public final class KeyboardShortcutsDialog extends JDialog {
    private final JEditorPane content = new JEditorPane("text/html", "");
    private final ThemeManager themeManager;
    private final Consumer<Theme> themeListener = this::applyTheme;

    public KeyboardShortcutsDialog(Window owner, ThemeManager themeManager) {
        super(owner, "Keyboard Shortcuts", ModalityType.APPLICATION_MODAL);
        this.themeManager = themeManager;
        setSize(620, 560);
        setMinimumSize(new Dimension(520, 360));
        setLocationRelativeTo(owner);
        content.setEditable(false);
        content.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));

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
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeShortcuts");
        getRootPane().getActionMap().put("closeShortcuts", new AbstractAction() {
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
        content.setText(shortcutsHtml(theme));
        content.setCaretPosition(0);
    }

    private static String shortcutsHtml(Theme theme) {
        StringBuilder html = new StringBuilder(
                "<html><body style='font-family:Inter,Segoe UI,sans-serif;font-size:13px;color:"
                        + hex(theme.primaryText()) + ";background:" + hex(theme.surface()) + "'>");
        for (ShortcutCatalog.ShortcutGroup group : ShortcutCatalog.groups()) {
            html.append("<h2>").append(group.name()).append("</h2><table cellpadding='4'>");
            for (ShortcutCatalog.Shortcut shortcut : group.shortcuts()) {
                html.append("<tr><td><b>").append(shortcut.keys())
                        .append("</b></td><td>").append(shortcut.description())
                        .append("</td></tr>");
            }
            html.append("</table>");
        }
        html.append("</body></html>");
        return html.toString();
    }

    private static String hex(java.awt.Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }
}
