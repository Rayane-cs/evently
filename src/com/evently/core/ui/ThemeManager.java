package com.evently.core.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.extras.FlatAnimatedLafChange;
import com.formdev.flatlaf.fonts.inter.FlatInterFont;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.prefs.BackingStoreException;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.prefs.Preferences;

/** Installs, switches, and persists the application appearance. */
public final class ThemeManager {
    private static final Logger LOGGER = Logger.getLogger(ThemeManager.class.getName());
    private static final String THEME_PREFERENCE = "theme";
    private static final String DEFAULT_FONT = "defaultFont";
    public static final String PAGE_TITLE_FONT_KEY = "Evently.pageTitleFont";
    public static final String SECTION_TITLE_FONT_KEY = "Evently.sectionTitleFont";
    public static final String BODY_FONT_KEY = "Evently.bodyFont";
    public static final String SECONDARY_FONT_KEY = "Evently.secondaryFont";
    public static final String METADATA_FONT_KEY = "Evently.metadataFont";

    private final Preferences preferences = Preferences.userNodeForPackage(ThemeManager.class);
    private final List<Consumer<Theme>> themeChangeListeners = new CopyOnWriteArrayList<>();
    private Theme currentTheme = Theme.light();
    private boolean initialized;

    public void installSavedTheme() {
        requireEdt();
        FlatInterFont.install();
        String savedTheme = preferences.get(THEME_PREFERENCE, "light");
        currentTheme = "dark".equals(savedTheme) ? Theme.dark() : Theme.light();
        install(currentTheme);
        initialized = true;
    }

    public void addThemeChangeListener(Consumer<Theme> listener) {
        requireEdt();
        themeChangeListeners.add(listener);
        listener.accept(currentTheme);
    }

    public void removeThemeChangeListener(Consumer<Theme> listener) {
        requireEdt();
        themeChangeListeners.remove(listener);
    }

    public Theme getCurrentTheme() {
        return currentTheme;
    }

    public void toggleTheme() {
        requireEdt();
        if (!initialized) {
            throw new IllegalStateException("The theme manager has not been initialized.");
        }

        Theme nextTheme = currentTheme.isDark() ? Theme.light() : Theme.dark();
        FlatAnimatedLafChange.showSnapshot();
        try {
            install(nextTheme);
            currentTheme = nextTheme;
            preferences.put(THEME_PREFERENCE, nextTheme.isDark() ? "dark" : "light");
            try {
                preferences.flush();
            } catch (BackingStoreException exception) {
                LOGGER.log(Level.SEVERE, "Unable to persist the selected theme.", exception);
                JOptionPane.showMessageDialog(
                        null,
                        "The theme changed, but Evently could not save your preference.",
                        "Theme preference error",
                        JOptionPane.ERROR_MESSAGE);
            }
        } catch (RuntimeException exception) {
            FlatAnimatedLafChange.stop();
            throw exception;
        }
        FlatAnimatedLafChange.hideSnapshotWithAnimation();
        notifyThemeChanged();
    }

    private void notifyThemeChanged() {
        for (Consumer<Theme> listener : themeChangeListeners) {
            listener.accept(currentTheme);
        }
    }

    private static void install(Theme theme) {
        boolean installed = FlatLaf.setup(theme.isDark() ? new FlatDarkLaf() : new FlatLightLaf());
        if (!installed) {
            throw new IllegalStateException("Could not install the " + theme.name() + " theme.");
        }

        applyDefaults(theme);
        FlatLaf.updateUI();
    }

    private static void applyDefaults(Theme theme) {
        Color text = theme.primaryText();
        Color surface = theme.surface();

        UIManager.put("Evently.primary", theme.primary());
        UIManager.put("Evently.secondary", theme.secondary());
        UIManager.put("Evently.background", theme.background());
        UIManager.put("Evently.surface", surface);
        UIManager.put("Evently.secondarySurface", theme.secondarySurface());
        UIManager.put("Evently.cardBackground", theme.cardBackground());
        UIManager.put("Evently.primaryText", text);
        UIManager.put("Evently.secondaryText", theme.secondaryText());
        UIManager.put("Evently.mutedText", theme.mutedText());
        UIManager.put("Evently.border", theme.border());
        UIManager.put("Evently.divider", theme.divider());
        UIManager.put("Evently.inputBackground", theme.inputBackground());
        UIManager.put("Evently.inputBorder", theme.inputBorder());
        UIManager.put("Evently.buttonBackground", theme.buttonBackground());
        UIManager.put("Evently.buttonForeground", theme.buttonForeground());
        UIManager.put("Evently.hoverBackground", theme.hoverBackground());
        UIManager.put("Evently.selectedBackground", theme.selectedBackground());
        UIManager.put("Evently.success", theme.success());
        UIManager.put("Evently.warning", theme.warning());
        UIManager.put("Evently.error", theme.error());
        UIManager.put("Evently.information", theme.information());

        UIManager.put(DEFAULT_FONT, font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("Label.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("Button.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("ToggleButton.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("TextField.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("PasswordField.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("TextArea.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("ComboBox.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("Table.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("TableHeader.font", font(FlatInterFont.FAMILY_SEMIBOLD, Font.PLAIN, 13));
        UIManager.put("Menu.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("MenuItem.font", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("OptionPane.messageFont", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put("OptionPane.buttonFont", font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put(PAGE_TITLE_FONT_KEY, font(FlatInterFont.FAMILY_SEMIBOLD, Font.PLAIN, 20));
        UIManager.put(SECTION_TITLE_FONT_KEY, font(FlatInterFont.FAMILY_SEMIBOLD, Font.PLAIN, 16));
        UIManager.put(BODY_FONT_KEY, font(FlatInterFont.FAMILY, Font.PLAIN, 13));
        UIManager.put(SECONDARY_FONT_KEY, font(FlatInterFont.FAMILY_LIGHT, Font.PLAIN, 13));
        UIManager.put(METADATA_FONT_KEY, font(FlatInterFont.FAMILY, Font.PLAIN, 11));

        UIManager.put("Panel.background", theme.background());
        UIManager.put("RootPane.background", theme.background());
        UIManager.put("Dialog.background", theme.surface());
        UIManager.put("Component.background", surface);
        UIManager.put("Component.foreground", text);
        UIManager.put("Component.borderColor", theme.border());
        UIManager.put("Component.focusColor", theme.primary());
        UIManager.put("Component.innerFocusColor", surface);
        UIManager.put("Component.arc", 12);
        UIManager.put("Component.focusWidth", 1);
        UIManager.put("Component.innerFocusWidth", 0);
        UIManager.put("Component.borderWidth", 1);
        UIManager.put("Component.padding", new Insets(7, 10, 7, 10));

        UIManager.put("Label.foreground", text);
        UIManager.put("Button.background", surface);
        UIManager.put("Button.foreground", text);
        UIManager.put("Button.hoverBackground", theme.hoverBackground());
        UIManager.put("Button.arc", 12);
        UIManager.put("Button.margin", new Insets(8, 14, 8, 14));
        UIManager.put("TextComponent.arc", 8);
        UIManager.put("TextField.background", theme.inputBackground());
        UIManager.put("TextField.foreground", text);
        UIManager.put("TextField.margin", new Insets(7, 10, 7, 10));
        UIManager.put("PasswordField.background", theme.inputBackground());
        UIManager.put("PasswordField.foreground", text);
        UIManager.put("TextArea.background", theme.inputBackground());
        UIManager.put("TextArea.foreground", text);
        UIManager.put("ComboBox.background", theme.inputBackground());
        UIManager.put("ComboBox.foreground", text);

        UIManager.put("Table.background", surface);
        UIManager.put("Table.foreground", text);
        UIManager.put("Table.alternateRowColor", theme.secondarySurface());
        UIManager.put("Table.selectionBackground", theme.selectedBackground());
        UIManager.put("Table.selectionForeground", text);
        UIManager.put("Table.gridColor", theme.divider());
        UIManager.put("Table.rowHeight", 36);
        UIManager.put("Table.cellMargins", new Insets(5, 8, 5, 8));
        UIManager.put("TableHeader.background", surface);
        UIManager.put("TableHeader.foreground", text);
        UIManager.put("TableHeader.height", 38);
        UIManager.put("List.selectionBackground", theme.selectedBackground());
        UIManager.put("List.selectionForeground", text);
        UIManager.put("MenuBar.background", surface);
        UIManager.put("Menu.foreground", text);
        UIManager.put("MenuItem.foreground", text);
        UIManager.put("MenuItem.selectionBackground", theme.selectedBackground());
        UIManager.put("MenuItem.selectionForeground", text);
    }

    private static Font font(String family, int style, int size) {
        return new Font(family, style, size);
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread()) {
            throw new IllegalStateException("Theme operations must run on the Swing Event Dispatch Thread.");
        }
    }
}
