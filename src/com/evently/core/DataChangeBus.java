package com.evently.core;

import javax.swing.SwingUtilities;
import java.util.concurrent.CopyOnWriteArraySet;

/** Lightweight application-wide data change notifications. */
public final class DataChangeBus {
    public enum ChangeType {
        EVENT_CREATED,
        EVENT_UPDATED,
        EVENT_ARCHIVED,
        PARTICIPANT_CREATED,
        PARTICIPANT_UPDATED,
        PARTICIPANT_ARCHIVED,
        CATEGORY_CHANGED,
        REGISTRATION_CHANGED
    }

    @FunctionalInterface
    public interface ChangeListener {
        void onDataChanged(ChangeType type);
    }

    private static final CopyOnWriteArraySet<ChangeListener> LISTENERS = new CopyOnWriteArraySet<>();

    private DataChangeBus() {
    }

    public static void register(ChangeListener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    public static void unregister(ChangeListener listener) {
        if (listener != null) {
            LISTENERS.remove(listener);
        }
    }

    public static void post(ChangeType type) {
        if (type == null) {
            return;
        }
        Runnable notification = () -> {
            for (ChangeListener listener : LISTENERS) {
                listener.onDataChanged(type);
            }
        };
        if (SwingUtilities.isEventDispatchThread()) {
            notification.run();
        } else {
            SwingUtilities.invokeLater(notification);
        }
    }
}
