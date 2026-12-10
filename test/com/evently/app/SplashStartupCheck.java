package com.evently.app;

import com.evently.core.ui.ThemeManager;

import javax.swing.SwingUtilities;

/** Small EDT and timing check for startup splash orchestration. */
public final class SplashStartupCheck {
    private SplashStartupCheck() {
    }

    public static void main(String[] args) {
        try {
            run();
            System.out.println("SplashStartupCheck passed");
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
            SplashScreen splash = new SplashScreen(themes);
            splash.updateProgress(65, "Initializing authentication state...");
            require(splash.isVisible() == false,
                    "Splash should not be visible until explicitly shown.");
            splash.dispose();
        });
        require(StartupTiming.remainingMinimumMillis(1000, 1000)
                        == StartupTiming.MINIMUM_DISPLAY_MILLIS,
                "Minimum splash duration calculation is incorrect.");
        require(StartupTiming.remainingMinimumMillis(1000, 1000 + 2000) == 0,
                "Slow startup should not add a negative remaining delay.");
        require(StartupTiming.remainingMinimumMillis(1000, 1750) == 750,
                "Remaining splash duration is incorrect.");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
