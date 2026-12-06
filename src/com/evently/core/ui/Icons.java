package com.evently.core.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;

import javax.swing.Icon;
import javax.swing.UIManager;
import java.awt.Color;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.logging.Logger;

/** Loads and caches application SVG icons from the classpath. */
public final class Icons {
    public static final List<String> EXPECTED_FILENAMES = List.of(
            "layout-dashboard.svg",
            "calendar.svg",
            "users.svg",
            "calendar-plus.svg",
            "user-plus.svg",
            "search.svg",
            "sun.svg",
            "moon.svg",
            "pencil.svg",
            "archive.svg",
            "x.svg",
            "check.svg",
            "info.svg",
            "alert-triangle.svg",
            "chevron-left.svg",
            "chevron-right.svg",
            "log-out.svg");

    private static final Logger LOGGER = Logger.getLogger(Icons.class.getName());
    private static final int ICON_SIZE = 20;
    private static final ConcurrentMap<String, Optional<FlatSVGIcon>> CACHE = new ConcurrentHashMap<>();

    private Icons() {
    }

    public static Optional<Icon> get(String filename) {
        if (filename == null || !filename.matches("[a-z0-9-]+\\.svg")) {
            throw new IllegalArgumentException("Icon name must be a lowercase SVG filename.");
        }

        return CACHE.computeIfAbsent(filename, Icons::load).map(icon -> (Icon) icon);
    }

    private static Optional<FlatSVGIcon> load(String filename) {
        FlatSVGIcon icon = new FlatSVGIcon(
                "icons/" + filename,
                ICON_SIZE,
                ICON_SIZE,
                Icons.class.getClassLoader());
        if (!icon.hasFound()) {
            LOGGER.warning("SVG icon not found: /icons/" + filename);
            return Optional.empty();
        }

        icon.setColorFilter(new FlatSVGIcon.ColorFilter((component, originalColor) -> {
            Color foreground = component == null ? null : component.getForeground();
            return foreground != null ? foreground : UIManager.getColor("Label.foreground");
        }));
        return Optional.of(icon);
    }
}
