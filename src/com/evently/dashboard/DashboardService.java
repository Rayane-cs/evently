package com.evently.dashboard;

import com.evently.core.db.Database;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Loads all dashboard aggregates through one service boundary. */
public final class DashboardService {
    private static final Logger LOGGER = Logger.getLogger(DashboardService.class.getName());
    private final DashboardDao dao;

    public DashboardService(Database database) {
        dao = new DashboardDao(database);
    }

    public DashboardData load() {
        try {
            return dao.load(LocalDateTime.now());
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to load dashboard data.", exception);
            throw new DashboardDataException("Could not load dashboard data.", exception);
        }
    }

    public static final class DashboardDataException extends RuntimeException {
        public DashboardDataException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
