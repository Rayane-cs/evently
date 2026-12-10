package com.evently.registration.service;

import com.evently.core.DataChangeBus;
import com.evently.core.db.Database;
import com.evently.event.dao.EventDao;
import com.evently.event.model.Event;
import com.evently.participant.dao.ParticipantDao;
import com.evently.registration.dao.RegistrationDao;
import com.evently.registration.model.Registration;
import com.evently.registration.model.RegistrationStatus;
import com.evently.auth.Session;
import com.evently.auth.model.Role;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Registration business rules, locking, capacity and waitlist coordination. */
public final class RegistrationService {
    private static final Logger LOGGER = Logger.getLogger(RegistrationService.class.getName());

    private final Database database;
    private final EventDao eventDao;
    private final ParticipantDao participantDao;
    private final RegistrationDao registrationDao;

    public RegistrationService(Database database) {
        this.database = database;
        this.eventDao = new EventDao(database);
        this.participantDao = new ParticipantDao(database);
        this.registrationDao = new RegistrationDao(database);
    }

    public RegistrationService(Database database, EventDao eventDao,
                               ParticipantDao participantDao, RegistrationDao registrationDao) {
        this.database = database;
        this.eventDao = eventDao;
        this.participantDao = participantDao;
        this.registrationDao = registrationDao;
    }

    public RegistrationOperationResult register(int eventId, int participantId) {
        return register(eventId, participantId, true);
    }

    public RegistrationOperationResult register(
            int eventId, int participantId, boolean allowWaitlist) {
        if (Session.current().isEmpty()) {
            return RegistrationOperationResult.invalid("Authentication is required.");
        }
        if (eventId <= 0) {
            return RegistrationOperationResult.invalid("A valid event ID is required.");
        }
        if (participantId <= 0) {
            return RegistrationOperationResult.invalid("A valid participant ID is required.");
        }

        RegistrationOperationResult result;
        try {
            result = inTransaction(connection -> {
                Optional<Event> eventResult = eventDao.findByIdForUpdate(connection, eventId);
                if (eventResult.isEmpty() || eventResult.get().archived()) {
                    return RegistrationOperationResult.invalid("Event not found.");
                }
                Event event = eventResult.get();
                if (!canManage(event)) {
                    return RegistrationOperationResult.invalid(
                            "You do not have permission to manage registrations for this event.");
                }
                if (event.cancelled()) {
                    return RegistrationOperationResult.invalid(
                            "Participants cannot register for a cancelled event.");
                }
                if (participantDao.findByIdForUpdate(connection, participantId).isEmpty()) {
                    return RegistrationOperationResult.invalid("Active participant not found.");
                }
                if (registrationDao.findByEventAndParticipant(
                        connection, eventId, participantId).isPresent()) {
                    return RegistrationOperationResult.invalid(
                            "This participant is already registered for the event.");
                }

                boolean full = registrationDao.countOccupied(connection, eventId)
                        >= event.maxParticipants();
                if (full && !allowWaitlist) {
                    return RegistrationOperationResult.waitlistConfirmationRequired();
                }
                RegistrationStatus status = full
                        ? RegistrationStatus.WAITLISTED
                        : RegistrationStatus.REGISTERED;
                return RegistrationOperationResult.success(
                        registrationDao.insert(connection, eventId, participantId, status));
            });
        } catch (RegistrationDataException exception) {
            if (isConstraintViolation(exception)) {
                return RegistrationOperationResult.invalid(
                        "This participant is already registered for the event.");
            }
            throw exception;
        }
        if (result.successful()) {
            DataChangeBus.post(DataChangeBus.ChangeType.REGISTRATION_CHANGED);
        }
        return result;
    }

    public RegistrationOperationResult cancel(long registrationId) {
        if (Session.current().isEmpty()) {
            return RegistrationOperationResult.invalid("Authentication is required.");
        }
        if (registrationId <= 0) {
            return RegistrationOperationResult.invalid("A valid registration ID is required.");
        }
        Optional<Registration> initial = findById(registrationId);
        if (initial.isEmpty()) {
            return RegistrationOperationResult.invalid("Registration not found.");
        }

        RegistrationOperationResult result = inTransaction(connection -> {
            Optional<Event> eventResult = eventDao.findByIdForUpdate(
                    connection, initial.get().eventId());
            if (eventResult.isEmpty()) {
                return RegistrationOperationResult.invalid("Event not found.");
            }
            Optional<Registration> currentResult =
                    registrationDao.findByIdForUpdate(connection, registrationId);
            if (currentResult.isEmpty()) {
                return RegistrationOperationResult.invalid("Registration not found.");
            }
            Registration current = currentResult.get();
            if (current.status() == RegistrationStatus.CANCELLED) {
                return RegistrationOperationResult.invalid("Registration is already cancelled.");
            }
            if (!registrationDao.updateStatus(
                    connection, registrationId, RegistrationStatus.CANCELLED)) {
                return RegistrationOperationResult.invalid("Registration not found.");
            }
            Event event = eventResult.get();
            if (!canManage(event)) {
                return RegistrationOperationResult.invalid(
                        "You do not have permission to manage registrations for this event.");
            }
            int promoted = 0;
            if (current.status().occupiesSeat() && !event.archived() && !event.cancelled()) {
                promoted = promoteWaitlist(connection, event);
            }
            return RegistrationOperationResult.success(promoted > 0
                    ? "Registration cancelled. The next waitlisted participant was promoted."
                    : "Registration cancelled.");
        });
        if (result.successful()) {
            DataChangeBus.post(DataChangeBus.ChangeType.REGISTRATION_CHANGED);
        }
        return result;
    }

    public RegistrationOperationResult markAttendance(
            long registrationId, RegistrationStatus status) {
        if (Session.current().isEmpty()) {
            return RegistrationOperationResult.invalid("Authentication is required.");
        }
        if (registrationId <= 0) {
            return RegistrationOperationResult.invalid("A valid registration ID is required.");
        }
        if (status != RegistrationStatus.ATTENDED && status != RegistrationStatus.ABSENT) {
            return RegistrationOperationResult.invalid(
                    "Attendance must be marked as attended or absent.");
        }
        Optional<Registration> initial = findById(registrationId);
        if (initial.isEmpty()) {
            return RegistrationOperationResult.invalid("Registration not found.");
        }

        RegistrationOperationResult result = inTransaction(connection -> {
            Optional<Event> event = eventDao.findByIdForUpdate(
                    connection, initial.get().eventId());
            if (event.isEmpty()) {
                return RegistrationOperationResult.invalid("Event not found.");
            }
            if (event.get().archived() || event.get().cancelled()) {
                return RegistrationOperationResult.invalid(
                        "Attendance cannot be updated for an archived or cancelled event.");
            }
            if (!canManage(event.get())) {
                return RegistrationOperationResult.invalid(
                        "You do not have permission to manage registrations for this event.");
            }
            Optional<Registration> current =
                    registrationDao.findByIdForUpdate(connection, registrationId);
            if (current.isEmpty()) {
                return RegistrationOperationResult.invalid("Registration not found.");
            }
            if (current.get().status() == RegistrationStatus.CANCELLED) {
                return RegistrationOperationResult.invalid(
                        "Attendance cannot be updated for a cancelled registration.");
            }
            if (current.get().status() == RegistrationStatus.WAITLISTED) {
                return RegistrationOperationResult.invalid(
                        "Waitlisted participants cannot have attendance recorded.");
            }
            registrationDao.updateStatus(connection, registrationId, status);
            return RegistrationOperationResult.success(
                    registrationDao.findById(connection, registrationId).orElseThrow(
                            () -> new SQLException("Updated registration could not be read back.")));
        });
        if (result.successful()) {
            DataChangeBus.post(DataChangeBus.ChangeType.REGISTRATION_CHANGED);
        }
        return result;
    }

    public CapacityUpdateResult updateEvent(Event event) {
        if (Session.current().isEmpty()) {
            return CapacityUpdateResult.invalid("Authentication is required.");
        }
        if (event == null || event.id() == null || event.id() <= 0) {
            return CapacityUpdateResult.invalid("A valid event is required.");
        }
        if (event.maxParticipants() < 1) {
            return CapacityUpdateResult.invalid("Maximum participants must be at least 1.");
        }

        CapacityUpdateResult result = inTransaction(connection -> {
            Optional<Event> existingResult = eventDao.findByIdForUpdate(connection, event.id());
            if (existingResult.isEmpty() || existingResult.get().archived()) {
                return CapacityUpdateResult.invalid("Event not found.");
            }
            Event existing = existingResult.get();
            if (!canManage(existing)) {
                return CapacityUpdateResult.invalid(
                        "You do not have permission to modify this event.");
            }
            long occupied = registrationDao.countOccupied(connection, event.id());
            if (event.maxParticipants() < occupied) {
                return CapacityUpdateResult.invalid(
                        "Maximum participants cannot be lower than the current registered attendance.");
            }
            if (!eventDao.update(connection, event)) {
                return CapacityUpdateResult.invalid("Event not found.");
            }
            int promoted = 0;
            if (!event.cancelled()
                    && (event.maxParticipants() > existing.maxParticipants()
                    || existing.cancelled())) {
                promoted = promoteWaitlist(connection, event);
            }
            Optional<Event> updated = eventDao.findById(connection, event.id());
            if (updated.isEmpty()) {
                throw new SQLException("Updated event could not be read back.");
            }
            return CapacityUpdateResult.success(updated.get(), promoted);
        });
        if (result.successful() && result.promotedCount() > 0) {
            DataChangeBus.post(DataChangeBus.ChangeType.REGISTRATION_CHANGED);
        }
        return result;
    }

    public Optional<Registration> findById(long id) {
        try {
            return registrationDao.findById(id);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to find registration.", exception);
            throw new RegistrationDataException("Could not load the registration.", exception);
        }
    }

    public List<Registration> listByEvent(int eventId) {
        try {
            return registrationDao.listByEvent(eventId);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to list event registrations.", exception);
            throw new RegistrationDataException("Could not list event registrations.", exception);
        }
    }

    public List<Registration> listByParticipant(int participantId) {
        try {
            return registrationDao.listByParticipant(participantId);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to list participant registrations.", exception);
            throw new RegistrationDataException("Could not list participant registrations.", exception);
        }
    }

    public List<Registration> listWaitlistedByEvent(int eventId) {
        try {
            return registrationDao.listByEventAndStatus(eventId, RegistrationStatus.WAITLISTED);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to list the event waitlist.", exception);
            throw new RegistrationDataException("Could not list the event waitlist.", exception);
        }
    }

    public long countByEventAndStatus(int eventId, RegistrationStatus status) {
        try {
            return registrationDao.countByEventAndStatus(eventId, status);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to count event registrations.", exception);
            throw new RegistrationDataException("Could not count event registrations.", exception);
        }
    }

    public long countOccupied(int eventId) {
        try {
            return registrationDao.countOccupied(eventId);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to count occupied event seats.", exception);
            throw new RegistrationDataException("Could not count occupied event seats.", exception);
        }
    }

    private boolean canManage(Event event) {
        var user = Session.current().orElse(null);
        if (user == null) {
            return false;
        }
        return user.role() == Role.ADMIN
                || (event.createdBy() != null && event.createdBy().equals(user.id()));
    }

    private int promoteWaitlist(Connection connection, Event event) throws SQLException {
        int promoted = 0;
        while (registrationDao.countOccupied(connection, event.id()) < event.maxParticipants()) {
            Optional<Registration> next =
                    registrationDao.findEarliestActiveWaitlisted(connection, event.id());
            if (next.isEmpty()) {
                break;
            }
            if (registrationDao.updateStatus(
                    connection, next.get().id(), RegistrationStatus.REGISTERED)) {
                promoted++;
            }
        }
        return promoted;
    }

    private <T> T inTransaction(SqlOperation<T> operation) {
        try (Connection connection = database.getConnection()) {
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = operation.execute(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            } finally {
                try {
                    if (connection.getAutoCommit() != autoCommit) {
                        connection.setAutoCommit(autoCommit);
                    }
                } catch (SQLException resetFailure) {
                    LOGGER.log(Level.WARNING,
                            "Unable to restore connection auto-commit before closing it.", resetFailure);
                }
            }
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Registration transaction failed.", exception);
            throw new RegistrationDataException("Could not complete the registration operation.", exception);
        }
    }

    private static boolean isConstraintViolation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLIntegrityConstraintViolationException
                    || cause instanceof SQLException sqlException
                    && ("23000".equals(sqlException.getSQLState()) || sqlException.getErrorCode() == 1062)) {
                return true;
            }
        }
        return false;
    }

    @FunctionalInterface
    private interface SqlOperation<T> {
        T execute(Connection connection) throws SQLException;
    }
}
