package com.evently.core.ui;

import java.awt.Color;

/** Centralized light and dark design tokens. */
public record Theme(
        String name,
        Color primary,
        Color secondary,
        Color background,
        Color surface,
        Color secondarySurface,
        Color cardBackground,
        Color primaryText,
        Color secondaryText,
        Color mutedText,
        Color border,
        Color divider,
        Color inputBackground,
        Color inputBorder,
        Color buttonBackground,
        Color buttonForeground,
        Color hoverBackground,
        Color selectedBackground,
        Color success,
        Color warning,
        Color error,
        Color information) {
    private static final Theme LIGHT = new Theme(
            "Light",
            color("#2563EB"),
            color("#1D4ED8"),
            color("#F8FAFC"),
            color("#FFFFFF"),
            color("#F8FAFC"),
            color("#FFFFFF"),
            color("#0F172A"),
            color("#64748B"),
            color("#64748B"),
            color("#E2E8F0"),
            color("#E2E8F0"),
            color("#FFFFFF"),
            color("#E2E8F0"),
            color("#2563EB"),
            color("#FFFFFF"),
            color("#1D4ED8"),
            color("#DBEAFE"),
            color("#16A34A"),
            color("#D97706"),
            color("#DC2626"),
            color("#2563EB"));

    private static final Theme DARK = new Theme(
            "Dark",
            color("#3B82F6"),
            color("#60A5FA"),
            color("#0B1220"),
            color("#111A2E"),
            color("#0B1220"),
            color("#111A2E"),
            color("#E5EAF3"),
            color("#94A3B8"),
            color("#94A3B8"),
            color("#243049"),
            color("#243049"),
            color("#111A2E"),
            color("#243049"),
            color("#3B82F6"),
            color("#0B1220"),
            color("#60A5FA"),
            color("#1E3A8A"),
            color("#22C55E"),
            color("#F59E0B"),
            color("#EF4444"),
            color("#3B82F6"));

    public static Theme light() {
        return LIGHT;
    }

    public static Theme dark() {
        return DARK;
    }

    public boolean isDark() {
        return "Dark".equals(name);
    }

    private static Color color(String hex) {
        return Color.decode(hex);
    }
}
