package com.evently.app;

/** Minimum splash-duration calculation. */
public final class StartupTiming {
    public static final long MINIMUM_DISPLAY_MILLIS = 1500;

    private StartupTiming() {
    }

    public static long remainingMinimumMillis(long startedAtMillis, long nowMillis) {
        long elapsed = Math.max(0, nowMillis - startedAtMillis);
        return Math.max(0, MINIMUM_DISPLAY_MILLIS - elapsed);
    }
}
