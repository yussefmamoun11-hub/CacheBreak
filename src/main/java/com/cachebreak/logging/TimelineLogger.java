package com.cachebreak.logging;

import com.cachebreak.model.TimelineEvent;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Thread-safe in-memory event logger.
 *
 * Events are returned in insertion order.
 * Returned lists are immutable snapshots.
 */
public class TimelineLogger {

    private final List<TimelineEvent> events = new ArrayList<>();

    /**
     * Creates and records an event using the current timestamp.
     *
     * @return the recorded event
     */
    public synchronized TimelineEvent log(
            String type,
            String description,
            String path,
            String cacheKey
    ) {
        TimelineEvent event = new TimelineEvent(
                Instant.now(),
                type,
                description,
                path,
                cacheKey
        );

        events.add(event);
        return event;
    }

    /**
     * Records an existing event.
     */
    public synchronized void add(TimelineEvent event) {
        events.add(Objects.requireNonNull(event, "Event cannot be null"));
    }

    /**
     * Returns an immutable snapshot in insertion order.
     */
    public synchronized List<TimelineEvent> getEvents() {
        return List.copyOf(events);
    }

    /**
     * Removes all recorded events.
     */
    public synchronized void clear() {
        events.clear();
    }

    /**
     * Returns the number of recorded events.
     */
    public synchronized int size() {
        return events.size();
    }
}