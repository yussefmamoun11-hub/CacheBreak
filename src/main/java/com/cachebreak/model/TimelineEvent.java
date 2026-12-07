package com.cachebreak.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable representation of an event recorded by the simulator.
 *
 * Events may include an optional request path and cache key.
 */
public record TimelineEvent(
        Instant timestamp,
        String type,
        String description,
        String path,
        String cacheKey
) {
    public TimelineEvent {
        Objects.requireNonNull(timestamp, "Timestamp cannot be null");
        Objects.requireNonNull(type, "Event type cannot be null");
        Objects.requireNonNull(description, "Description cannot be null");

        if (type.isBlank()) {
            throw new IllegalArgumentException("Event type cannot be blank");
        }

        if (description.isBlank()) {
            throw new IllegalArgumentException("Description cannot be blank");
        }
    }
}