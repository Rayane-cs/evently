package com.evently.event.service;

import com.evently.core.DataChangeBus;
import com.evently.core.db.Database;
import com.evently.event.dao.CategoryDao;
import com.evently.event.dao.EventDao;
import com.evently.event.model.Category;
import com.evently.event.model.Event;
import com.evently.event.model.EventStatus;
import com.evently.participant.dao.ParticipantDao;
import com.evently.registration.dao.RegistrationDao;
import com.evently.registration.service.CapacityUpdateResult;
import com.evently.registration.service.RegistrationDataException;
import com.evently.registration.service.RegistrationService;
import com.evently.auth.Session;
import com.evently.auth.model.Role;

import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Business rules and persistence coordination for events. */
public final class EventService {
    private static final Logger LOGGER = Logger.getLogger(EventService.class.getName());

    private final Database database;
    private final EventDao eventDao;
    private final CategoryDao categoryDao;
    private final RegistrationService registrationService;

    public EventService(Database database) {
        this.database = database;
        this.eventDao = new EventDao(database);
        this.categoryDao = new CategoryDao(database);
        this.registrationService = new RegistrationService(database);
    }

    public EventService(Database database, EventDao eventDao, CategoryDao categoryDao) {
        this.database = database;
        this.eventDao = eventDao;
        this.categoryDao = categoryDao;
        this.registrationService = new RegistrationService(
                database, eventDao, new ParticipantDao(database), new RegistrationDao(database));
    }

    public EventOperationResult create(Event event, boolean saveDespiteConflict) {
        if (Session.current().isEmpty()) {
            return EventOperationResult.invalid("Authentication is required.");
        }
        Integer actorId = Session.current().get().id();
        event = new Event(event.id(), event.name(), event.description(),
                event.categoryId(), event.categoryName(), event.startDateTime(),
                event.endDateTime(), event.location(), event.maxParticipants(),
                event.cancelled(), event.archived(), actorId,
                event.createdAt(), event.updatedAt());
        String invalid = validate(event, true, false);
        if (invalid != null) {
            return EventOperationResult.invalid(invalid);
        }

        EventConflictResult conflict = checkConflict(event, null);
        if (conflict.conflict() && !saveDespiteConflict) {
            return EventOperationResult.conflict(event, conflict);
        }

        try {
            int id = eventDao.insert(event);
            Optional<Event> saved = eventDao.findById(id);
            if (saved.isEmpty()) {
                throw new SQLException("Event was inserted but could not be read back.");
            }
            Event created = saved.get();
            DataChangeBus.post(DataChangeBus.ChangeType.EVENT_CREATED);
            return EventOperationResult.success(created);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to create event.", exception);
            throw new EventDataException("Could not create the event.", exception);
        }
    }

    public EventOperationResult update(Event event, boolean saveDespiteConflict) {
        if (Session.current().isEmpty()) {
            return EventOperationResult.invalid("Authentication is required.");
        }
        if (event.id() == null) {
            return EventOperationResult.invalid("Event ID is required.");
        }

        Optional<Event> existing;
        try {
            existing = eventDao.findById(event.id());
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to load event for update.", exception);
            throw new EventDataException("Could not load the event.", exception);
        }
        if (existing.isEmpty()) {
            return EventOperationResult.invalid("Event not found.");
        }
        if (!canManage(existing.get())) {
            return EventOperationResult.invalid(
                    "You do not have permission to modify this event.");
        }

        boolean startChanged = !existing.get().startDateTime().equals(event.startDateTime());
        String invalid = validate(event, false, startChanged);
        if (invalid != null) {
            return EventOperationResult.invalid(invalid);
        }

        EventConflictResult conflict = checkConflict(event, event.id());
        if (conflict.conflict() && !saveDespiteConflict) {
            return EventOperationResult.conflict(event, conflict);
        }

        try {
            CapacityUpdateResult updateResult = registrationService.updateEvent(event);
            if (!updateResult.successful()) {
                return EventOperationResult.invalid(updateResult.message());
            }
            DataChangeBus.post(DataChangeBus.ChangeType.EVENT_UPDATED);
            return EventOperationResult.success(updateResult.event());
        } catch (RegistrationDataException exception) {
            throw new EventDataException("Could not update the event.", exception);
        }
    }

    public boolean archive(int eventId) {
        if (Session.current().isEmpty()) {
            throw new EventDataException("Authentication is required.");
        }
        Optional<Event> existing;
        try {
            existing = eventDao.findById(eventId);
        } catch (SQLException exception) {
            throw new EventDataException("Could not load the event.", exception);
        }
        if (existing.isEmpty()) {
            return false;
        }
        if (!canManage(existing.get())) {
            throw new EventDataException("You do not have permission to archive this event.");
        }
        try {
            boolean archived = eventDao.archive(eventId);
            if (archived) {
                DataChangeBus.post(DataChangeBus.ChangeType.EVENT_ARCHIVED);
            }
            return archived;
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to archive event.", exception);
            throw new EventDataException("Could not archive the event.", exception);
        }
    }

    public Optional<Event> findById(int eventId) {
        try {
            return eventDao.findById(eventId);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to find event.", exception);
            throw new EventDataException("Could not load the event.", exception);
        }
    }

    public Optional<Event> findByIdIncludingArchived(int eventId) {
        try {
            return eventDao.findByIdIncludingArchived(eventId);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to find event including archived records.", exception);
            throw new EventDataException("Could not load the event.", exception);
        }
    }

    public List<Event> search(String name, Integer categoryId, EventStatus status) {
        try {
            return eventDao.search(name, categoryId, status);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search events.", exception);
            throw new EventDataException("Could not search events.", exception);
        }
    }

    public List<Event> listUpcoming() {
        try {
            return eventDao.listUpcoming();
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to list upcoming events.", exception);
            throw new EventDataException("Could not list upcoming events.", exception);
        }
    }

    public Map<YearMonth, Long> countByMonth() {
        try {
            return eventDao.countByMonth();
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to count events by month.", exception);
            throw new EventDataException("Could not retrieve monthly statistics.", exception);
        }
    }

    public Map<String, Long> countByCategory() {
        try {
            return eventDao.countByCategory();
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to count events by category.", exception);
            throw new EventDataException("Could not retrieve category statistics.", exception);
        }
    }

    private boolean canManage(Event event) {
        var user = Session.current().orElse(null);
        if (user == null) {
            return false;
        }
        if (user.role() == Role.ADMIN) {
            return true;
        }
        return event.createdBy() != null
                && event.createdBy().equals(user.id());
    }

    public EventConflictResult checkConflict(Event event, Integer excludedEventId) {
        String normalized = normalizeLocation(event.location());
        try {
            boolean conflict = eventDao.hasConflict(event.location(), event.startDateTime(),
                    event.endDateTime(), excludedEventId);
            return conflict ? EventConflictResult.detected(normalized) : EventConflictResult.none(normalized);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to check event conflict.", exception);
            throw new EventDataException("Could not check event conflicts.", exception);
        }
    }

    public Optional<Category> findCategory(int categoryId) {
        try {
            return categoryDao.findById(categoryId);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to load category.", exception);
            throw new EventDataException("Could not load event categories.", exception);
        }
    }

    public List<Category> listCategories() {
        try {
            return categoryDao.findAll();
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to list categories.", exception);
            throw new EventDataException("Could not load event categories.", exception);
        }
    }

    private String validate(Event event, boolean isCreate, boolean startChanged) {
        if (event == null) {
            return "Event data is required.";
        }
        if (event.name() == null || event.name().trim().isEmpty()) {
            return "Event name is required.";
        }
        if (event.name().trim().length() > 150) {
            return "Event name must not exceed 150 characters.";
        }
        if (event.categoryId() <= 0) {
            return "A category must be selected.";
        }
        if (event.location() == null || event.location().trim().isEmpty()) {
            return "Location is required.";
        }
        if (event.location().trim().length() > 200) {
            return "Location must not exceed 200 characters.";
        }
        if (event.startDateTime() == null || event.endDateTime() == null) {
            return "Start and end date/time are required.";
        }
        if (!event.endDateTime().isAfter(event.startDateTime())) {
            return "End date/time must be after start date/time.";
        }
        if (event.maxParticipants() < 1) {
            return "Maximum participants must be at least 1.";
        }
        if (isCreate && event.startDateTime().isBefore(LocalDateTime.now())) {
            return "A new event cannot start in the past.";
        }
        if (!isCreate && startChanged && event.startDateTime().isBefore(LocalDateTime.now())) {
            return "An edited event cannot move to a past start date.";
        }

        try {
            if (categoryDao.findById(event.categoryId()).isEmpty()) {
                return "The selected category does not exist.";
            }
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to validate event category.", exception);
            throw new EventDataException("Could not validate the event category.", exception);
        }
        return null;
    }

    private static String normalizeLocation(String location) {
        if (location == null) {
            return "";
        }
        return location.toLowerCase(Locale.ROOT).replace(" ", "");
    }
}
