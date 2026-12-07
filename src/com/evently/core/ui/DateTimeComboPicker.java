package com.evently.core.ui;

import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.Year;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * A reusable date/time selection component with separate combo boxes for
 * day, month, year, hour, and minute (5-minute increments).
 */
public final class DateTimeComboPicker extends JPanel {
    private final JComboBox<Integer> dayCombo;
    private final JComboBox<Month> monthCombo;
    private final JComboBox<Integer> yearCombo;
    private final JComboBox<Integer> hourCombo;
    private final JComboBox<Integer> minuteCombo;

    private LocalDateTime minimumDateTime;
    private Consumer<LocalDateTime> changeListener;

    public DateTimeComboPicker() {
        super(new GridBagLayout());
        setOpaque(false);

        dayCombo = new JComboBox<>();
        monthCombo = new JComboBox<>(Month.values());
        yearCombo = new JComboBox<>();
        hourCombo = new JComboBox<>();
        minuteCombo = new JComboBox<>();

        initializeCombos();
        layoutComponents();
        addListeners();

        // Initialize to current date/time
        setDateTime(LocalDateTime.now());
    }

    private void initializeCombos() {
        // Years: current year to current year + 5
        int currentYear = Year.now().getValue();
        for (int y = currentYear; y <= currentYear + 5; y++) {
            yearCombo.addItem(y);
        }

        // Hours: 0-23
        for (int h = 0; h < 24; h++) {
            hourCombo.addItem(h);
        }

        // Minutes: 0-55 in 5-minute increments
        for (int m = 0; m < 60; m += 5) {
            minuteCombo.addItem(m);
        }

        // Configure renderers for better display
        monthCombo.setRenderer((list, value, index, selected, focus) -> {
            if (value == null) return new javax.swing.JLabel("");
            return new javax.swing.JLabel(value.getDisplayName(TextStyle.FULL, Locale.getDefault()));
        });

        dayCombo.setRenderer((list, value, index, selected, focus) -> {
            if (value == null) return new javax.swing.JLabel("");
            return new javax.swing.JLabel(String.format("%02d", value));
        });

        hourCombo.setRenderer((list, value, index, selected, focus) -> {
            if (value == null) return new javax.swing.JLabel("");
            return new javax.swing.JLabel(String.format("%02d", value));
        });

        minuteCombo.setRenderer((list, value, index, selected, focus) -> {
            if (value == null) return new javax.swing.JLabel("");
            return new javax.swing.JLabel(String.format("%02d", value));
        });

        yearCombo.setRenderer((list, value, index, selected, focus) -> {
            if (value == null) return new javax.swing.JLabel("");
            return new javax.swing.JLabel(value.toString());
        });
    }

    private void layoutComponents() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(2, 2, 2, 2);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;

        // Day
        gbc.gridx = 0;
        gbc.weightx = 0;
        add(createLabeledCombo("Day", dayCombo), gbc);

        // Month
        gbc.gridx = 1;
        gbc.weightx = 1;
        add(createLabeledCombo("Month", monthCombo), gbc);

        // Year
        gbc.gridx = 2;
        gbc.weightx = 0;
        add(createLabeledCombo("Year", yearCombo), gbc);

        // Hour
        gbc.gridx = 3;
        gbc.weightx = 0;
        add(createLabeledCombo("Hour", hourCombo), gbc);

        // Minute
        gbc.gridx = 4;
        gbc.weightx = 0;
        add(createLabeledCombo("Min", minuteCombo), gbc);
    }

    private JComponent createLabeledCombo(String label, JComboBox<?> combo) {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(0, 0, 0, 4);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.weightx = 0;

        javax.swing.JLabel lbl = new javax.swing.JLabel(label);
        lbl.setFont(javax.swing.UIManager.getFont("Evently.metadataFont"));
        lbl.setForeground(javax.swing.UIManager.getColor("Evently.mutedText"));
        panel.add(lbl, gbc);

        gbc.gridy = 1;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        panel.add(combo, gbc);

        return panel;
    }

    private final java.awt.event.ItemListener dateChangeListener = e -> {
        if (e.getStateChange() == java.awt.event.ItemEvent.SELECTED) {
            updateDays();
            validateAndNotify();
        }
    };

    private final java.awt.event.ItemListener timeChangeListener = e -> {
        if (e.getStateChange() == java.awt.event.ItemEvent.SELECTED) {
            validateAndNotify();
        }
    };

    private final java.awt.event.ItemListener dayChangeListener = e -> {
        if (e.getStateChange() == java.awt.event.ItemEvent.SELECTED) {
            validateAndNotify();
        }
    };

    private void addListeners() {
        monthCombo.addItemListener(dateChangeListener);
        yearCombo.addItemListener(dateChangeListener);
        hourCombo.addItemListener(timeChangeListener);
        minuteCombo.addItemListener(timeChangeListener);
        dayCombo.addItemListener(dayChangeListener);
    }

    private void updateDays() {
        Month month = (Month) monthCombo.getSelectedItem();
        Integer year = (Integer) yearCombo.getSelectedItem();

        if (month == null || year == null) {
            return;
        }

        int maxDay = month.length(Year.isLeap(year));
        Integer currentDay = (Integer) dayCombo.getSelectedItem();
        if (currentDay == null) currentDay = 1;

        dayCombo.removeAllItems();
        for (int d = 1; d <= maxDay; d++) {
            dayCombo.addItem(d);
        }

        // Restore selection if valid, otherwise select last valid day
        if (currentDay <= maxDay) {
            dayCombo.setSelectedItem(currentDay);
        } else {
            dayCombo.setSelectedItem(maxDay);
        }
    }

    private void validateAndNotify() {
        // Don't validate during initialization when combo boxes might be null
        if (dayCombo == null || monthCombo == null || yearCombo == null ||
            hourCombo == null || minuteCombo == null) {
            return;
        }
        LocalDateTime dateTime = getDateTimeInternal();
        if (dateTime != null && minimumDateTime != null && dateTime.isBefore(minimumDateTime)) {
            // Could add visual feedback here (e.g., red border)
            // For now, we just notify the listener
        }
        if (changeListener != null && dateTime != null) {
            changeListener.accept(dateTime);
        }
    }

    private LocalDateTime getDateTimeInternal() {
        // Handle initialization phase when combo boxes might be null
        if (dayCombo == null || monthCombo == null || yearCombo == null ||
            hourCombo == null || minuteCombo == null) {
            return null;
        }

        Integer day = (Integer) dayCombo.getSelectedItem();
        Month month = (Month) monthCombo.getSelectedItem();
        Integer year = (Integer) yearCombo.getSelectedItem();
        Integer hour = (Integer) hourCombo.getSelectedItem();
        Integer minute = (Integer) minuteCombo.getSelectedItem();

        if (day == null || month == null || year == null || hour == null || minute == null) {
            return null;
        }

        try {
            return LocalDateTime.of(year, month, day, hour, minute);
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }

    /**
     * Returns the currently selected date and time.
     *
     * @return the selected LocalDateTime, or null if incomplete
     */
    public LocalDateTime getDateTime() {
        return getDateTimeInternal();
    }

    /**
     * Sets the date and time, updating all combo boxes.
     *
     * @param dateTime the date and time to set
     */
    public void setDateTime(LocalDateTime dateTime) {
        Objects.requireNonNull(dateTime, "dateTime cannot be null");
        if (!containsYear(dateTime.getYear())) {
            yearCombo.addItem(dateTime.getYear());
        }

        // Temporarily remove listeners to avoid cascading updates
        monthCombo.removeItemListener(dateChangeListener);
        yearCombo.removeItemListener(dateChangeListener);
        hourCombo.removeItemListener(timeChangeListener);
        minuteCombo.removeItemListener(timeChangeListener);
        dayCombo.removeItemListener(dayChangeListener);

        yearCombo.setSelectedItem(dateTime.getYear());
        monthCombo.setSelectedItem(dateTime.getMonth());
        updateDays();
        dayCombo.setSelectedItem(dateTime.getDayOfMonth());
        hourCombo.setSelectedItem(dateTime.getHour());
        minuteCombo.setSelectedItem(dateTime.getMinute());

        // Re-add listeners
        addListeners();
    }

    private boolean containsYear(int year) {
        for (int i = 0; i < yearCombo.getItemCount(); i++) {
            if (yearCombo.getItemAt(i) == year) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sets the minimum allowed date and time.
     * Does not automatically change the current selection.
     *
     * @param minimum the minimum allowed date/time, or null to clear
     */
    public void setMinimum(LocalDateTime minimum) {
        this.minimumDateTime = minimum;
        validateAndNotify();
    }

    /**
     * Returns the minimum allowed date and time.
     *
     * @return the minimum date/time, or null if not set
     */
    public LocalDateTime getMinimum() {
        return minimumDateTime;
    }

    /**
     * Adds a change listener that is notified when the date/time changes.
     *
     * @param listener the listener to add
     */
    public void addChangeListener(Consumer<LocalDateTime> listener) {
        this.changeListener = listener;
    }

    /**
     * Removes the change listener.
     */
    public void removeChangeListener() {
        this.changeListener = null;
    }

    /**
     * Checks if the current selection is valid (not before minimum).
     *
     * @return true if valid, false otherwise
     */
    public boolean isValid() {
        // Don't validate during initialization
        if (dayCombo == null || monthCombo == null || yearCombo == null ||
            hourCombo == null || minuteCombo == null) {
            return true;
        }
        LocalDateTime current = getDateTimeInternal();
        if (current == null || minimumDateTime == null) {
            return current != null;
        }
        return !current.isBefore(minimumDateTime);
    }

    /**
     * Returns a list of validation errors for the current selection.
     *
     * @return list of error messages (empty if valid)
     */
    public List<String> getValidationErrors() {
        List<String> errors = new ArrayList<>();
        // Don't validate during initialization
        if (dayCombo == null || monthCombo == null || yearCombo == null ||
            hourCombo == null || minuteCombo == null) {
            return errors;
        }
        LocalDateTime current = getDateTimeInternal();

        if (current == null) {
            errors.add("Incomplete date/time selection");
            return errors;
        }

        if (minimumDateTime != null && current.isBefore(minimumDateTime)) {
            errors.add("Date/time must be on or after " + minimumDateTime.toLocalDate() + " " + minimumDateTime.toLocalTime());
        }

        return errors;
    }
}