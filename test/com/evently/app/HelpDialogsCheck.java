package com.evently.app;

import com.evently.core.ui.ThemeManager;

import javax.swing.SwingUtilities;
import java.util.Set;
import java.util.stream.Collectors;

/** EDT construction check for Help, About, and shortcut reference dialogs. */
public final class HelpDialogsCheck {
    private HelpDialogsCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("HelpDialogsCheck passed");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ThemeManager themes = new ThemeManager();
            themes.installSavedTheme();
            HelpDialog help = new HelpDialog(null, themes);
            KeyboardShortcutsDialog shortcuts = new KeyboardShortcutsDialog(null, themes);
            AboutDialog about = new AboutDialog(null, themes);
            require("Evently Help".equals(help.getTitle()), "Help dialog title is incorrect");
            require("Keyboard Shortcuts".equals(shortcuts.getTitle()),
                    "Shortcut dialog title is incorrect");
            require("About Evently".equals(about.getTitle()), "About dialog title is incorrect");

            Set<String> keys = ShortcutCatalog.groups().stream()
                    .flatMap(group -> group.shortcuts().stream())
                    .map(ShortcutCatalog.Shortcut::keys)
                    .collect(Collectors.toSet());
            for (String key : Set.of("Ctrl + 1", "Ctrl + 2", "Ctrl + 3", "Ctrl + 4",
                    "F5", "Ctrl + Q", "Ctrl + Shift + N", "Ctrl + F",
                    "Ctrl + S", "Escape", "F1", "Ctrl + T")) {
                require(keys.contains(key), "Shortcut reference is missing: " + key);
            }
            help.dispose();
            shortcuts.dispose();
            about.dispose();
            themes.toggleTheme();
        });
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
