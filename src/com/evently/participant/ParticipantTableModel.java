package com.evently.participant;

import com.evently.participant.model.Participant;

import javax.swing.table.AbstractTableModel;
import java.time.LocalDateTime;
import java.util.List;

/** Table data model for active participants. */
public final class ParticipantTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {
            "First name", "Last name", "E-mail", "Phone", "Company", "Added"
    };

    private List<Participant> participants = List.of();

    public void setParticipants(List<Participant> participants) {
        this.participants = List.copyOf(participants);
        fireTableDataChanged();
    }

    public Participant getParticipant(int modelRow) {
        return participants.get(modelRow);
    }

    @Override
    public int getRowCount() {
        return participants.size();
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
        return columnIndex == 5 ? LocalDateTime.class : String.class;
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        Participant participant = participants.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> participant.firstName();
            case 1 -> participant.lastName();
            case 2 -> participant.email();
            case 3 -> participant.phone();
            case 4 -> participant.company();
            case 5 -> participant.createdAt();
            default -> throw new IndexOutOfBoundsException("Unknown participant column: " + columnIndex);
        };
    }
}
