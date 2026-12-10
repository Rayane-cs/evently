package com.evently.event;

import com.evently.core.DataChangeBus;
import com.evently.core.config.AppConfig;
import com.evently.core.db.Database;
import com.evently.event.model.Category;
import com.evently.event.model.Event;
import com.evently.event.model.EventStatus;
import com.evently.event.service.EventOperationResult;
import com.evently.event.service.EventService;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/** Disposable integration check for event backend operations. */
public final class EventBackendCheck {
    private EventBackendCheck() {
    }

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.load();
        Database database = new Database(config);
        database.initialize();
        com.evently.auth.TestAuth.signIn(database);
        EventService service = new EventService(database);

        AtomicInteger notifications = new AtomicInteger();
        DataChangeBus.ChangeListener listener =
                type -> notifications.incrementAndGet();
        DataChangeBus.register(listener);

        Event testEvent = null;
        try {
            Category category = service.listCategories().get(0);
            String uniqueName = "Backend Check " + System.currentTimeMillis();
            LocalDateTime start = LocalDateTime.now().plusDays(3).withSecond(0).withNano(0);
            LocalDateTime end = start.plusHours(2);

            testEvent = new Event(
                    null,
                    uniqueName,
                    "Temporary isolated backend verification.",
                    category.id(),
                    category.name(),
                    start,
                    end,
                    "Backend Test Room",
                    25,
                    false,
                    false,
                    null,
                    null,
                    null);

            EventOperationResult created = service.create(testEvent, false);
            require(created.outcome() == EventOperationResult.Outcome.SUCCESS,
                    "event creation failed: " + created.message());
            testEvent = created.event();

            Event found = service.findById(testEvent.id()).orElseThrow();
            require(found.name().equals(uniqueName), "event lookup failed");

            Event updated = new Event(
                    testEvent.id(),
                    uniqueName + " Updated",
                    testEvent.description(),
                    testEvent.categoryId(),
                    testEvent.categoryName(),
                    testEvent.startDateTime(),
                    testEvent.endDateTime(),
                    testEvent.location(),
                    30,
                    false,
                    false,
                    testEvent.createdBy(),
                    testEvent.createdAt(),
                    testEvent.updatedAt());
            EventOperationResult updateResult = service.update(updated, false);
            require(updateResult.outcome() == EventOperationResult.Outcome.SUCCESS,
                    "event update failed: " + updateResult.message());
            testEvent = updateResult.event();
            Integer testEventId = testEvent.id();

            List<Event> byName = service.search("Backend Check", category.id(), EventStatus.UPCOMING);
            require(byName.stream().anyMatch(event -> event.id().equals(testEventId)),
                    "name/category/status search failed");

            List<Event> upcoming = service.listUpcoming();
            require(upcoming.stream().anyMatch(event -> event.id().equals(testEventId)),
                    "upcoming event lookup failed");

            Map<?, Long> monthly = service.countByMonth();
            Map<String, Long> categories = service.countByCategory();
            require(!monthly.isEmpty(), "monthly statistics returned no rows");
            require(categories.containsKey(category.name()), "category statistics missing");

            Event overlapping = new Event(
                    null,
                    uniqueName + " Conflict",
                    null,
                    category.id(),
                    category.name(),
                    start.plusMinutes(30),
                    end.plusMinutes(30),
                    "backendtestroom",
                    10,
                    false,
                    false,
                    null,
                    null,
                    null);
            EventOperationResult conflict = service.create(overlapping, false);
            require(conflict.outcome() == EventOperationResult.Outcome.CONFLICT,
                    "overlap conflict was not detected");

            Event invalidDate = new Event(
                    null,
                    uniqueName + " Invalid",
                    null,
                    category.id(),
                    category.name(),
                    end,
                    start,
                    "Invalid Date Room",
                    10,
                    false,
                    false,
                    null,
                    null,
                    null);
            require(service.create(invalidDate, false).outcome()
                            == EventOperationResult.Outcome.INVALID,
                    "invalid date range was accepted");

            Event invalidCapacity = new Event(
                    null,
                    uniqueName + " Capacity",
                    null,
                    category.id(),
                    category.name(),
                    start,
                    end,
                    "Invalid Capacity Room",
                    0,
                    false,
                    false,
                    null,
                    null,
                    null);
            require(service.create(invalidCapacity, false).outcome()
                            == EventOperationResult.Outcome.INVALID,
                    "invalid capacity was accepted");

            require(service.archive(testEvent.id()), "event archive failed");
            require(service.findById(testEvent.id()).isEmpty(),
                    "archived event remains in ordinary lookups");
            require(service.search(uniqueName, null, null).stream()
                            .noneMatch(event -> event.id().equals(testEventId)),
                    "archived event remains in search");

            require(notifications.get() >= 3,
                    "data change notifications were not posted");

            System.out.println("EventBackendCheck passed");
        } finally {
            if (testEvent != null && testEvent.id() != null) {
                service.archive(testEvent.id());
            }
            DataChangeBus.unregister(listener);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
