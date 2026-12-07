package com.evently.event;

import com.evently.event.model.Event;
import com.evently.event.model.EventStatus;

import javax.swing.table.AbstractTableModel;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/** Table model for event browsing. */
public final class EventTableModel extends AbstractTableModel {
    private static final String[] COLUMNS =
            {"Name", "Category", "Start", "End", "Location", "Seats", "Status"};
    private static final DateTimeFormatter FORMATTER =
            DateTimeFormatter.ofPattern("MMM d, yyyy  HH:mm");

    private List<Event> events = new ArrayList<>();

    public void setEvents(List<Event> events) {
        this.events = new ArrayList<>(events);
        fireTableDataChanged();
    }

    public Event getEvent(int row) {
        return events.get(row);
    }

    @Override
    public int getRowCount() {
        return events.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMNS.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMNS[column];
    }

    @Override
    public Class<?> getColumnClass(int columnIndex) {
        if (columnIndex == 6) {
            return EventStatus.class;
        }
        return String.class;
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        Event event = events.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> event.name();
            case 1 -> event.categoryName();
            case 2 -> FORMATTER.format(event.startDateTime());
            case 3 -> FORMATTER.format(event.endDateTime());
            case 4 -> event.location();
            case 5 -> "— / " + event.maxParticipants();
            case 6 -> event.getStatus();
            default -> null;
        };
    }
}
