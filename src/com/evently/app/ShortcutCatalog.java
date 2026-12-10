package com.evently.app;

import java.util.List;

/** Single source for user-facing shortcut documentation and audit. */
public final class ShortcutCatalog {
    private ShortcutCatalog() {
    }

    public static List<ShortcutGroup> groups() {
        return List.of(
                new ShortcutGroup("Navigation", List.of(
                        new Shortcut("Ctrl + 1", "Dashboard"),
                        new Shortcut("Ctrl + 2", "Events"),
                        new Shortcut("Ctrl + 3", "Participants"),
                        new Shortcut("Ctrl + 4", "Calendar"))),
                new ShortcutGroup("General", List.of(
                        new Shortcut("F5", "Refresh current screen"),
                        new Shortcut("F1", "Open Help / Instructions"),
                        new Shortcut("Ctrl + Q", "Exit application"),
                        new Shortcut("Ctrl + S", "Save active event or participant form"))),
                new ShortcutGroup("Events", List.of(
                        new Shortcut("Ctrl + N", "Create event"),
                        new Shortcut("Ctrl + F", "Search events"),
                        new Shortcut("Ctrl + E", "Edit selected event"),
                        new Shortcut("Delete", "Archive selected event"),
                        new Shortcut("Enter", "Open selected event details"),
                        new Shortcut("Escape", "Close event details or cancel event form"))),
                new ShortcutGroup("Participants", List.of(
                        new Shortcut("Ctrl + Shift + N", "Add participant"),
                        new Shortcut("Ctrl + F", "Search participants"),
                        new Shortcut("Escape", "Cancel participant form"))),
                new ShortcutGroup("Other", List.of(
                        new Shortcut("Ctrl + T", "Toggle light/dark theme"),
                        new Shortcut("Escape", "Close a participant-events dialog")))
        );
    }

    public record Shortcut(String keys, String description) {
    }

    public record ShortcutGroup(String name, List<Shortcut> shortcuts) {
    }
}
