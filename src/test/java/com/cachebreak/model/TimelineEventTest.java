package com.cachebreak.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class TimelineEventTest {

    @Test
    void shouldCreateValidEvent() {
        Instant timestamp = Instant.parse("2026-12-06T18:00:00Z");

        TimelineEvent event = new TimelineEvent(
                timestamp,
                "CACHE_HIT",
                "A cached response was served",
                "/home",
                "GET:/home"
        );

        assertEquals(timestamp, event.timestamp());
        assertEquals("CACHE_HIT", event.type());
        assertEquals("A cached response was served", event.description());
        assertEquals("/home", event.path());
        assertEquals("GET:/home", event.cacheKey());
    }

    @Test
    void shouldAllowOptionalPathAndCacheKey() {
        TimelineEvent event = new TimelineEvent(
                Instant.now(),
                "SERVER_STARTED",
                "Origin server started",
                null,
                null
        );

        assertNull(event.path());
        assertNull(event.cacheKey());
    }

    @Test
    void shouldRejectNullTimestamp() {
        assertThrows(
                NullPointerException.class,
                () -> new TimelineEvent(null, "INFO", "Description", null, null)
        );
    }

    @Test
    void shouldRejectNullType() {
        assertThrows(
                NullPointerException.class,
                () -> new TimelineEvent(Instant.now(), null, "Description", null, null)
        );
    }

    @Test
    void shouldRejectNullDescription() {
        assertThrows(
                NullPointerException.class,
                () -> new TimelineEvent(Instant.now(), "INFO", null, null, null)
        );
    }

    @Test
    void shouldRejectBlankType() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimelineEvent(Instant.now(), " ", "Description", null, null)
        );
    }

    @Test
    void shouldRejectBlankDescription() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimelineEvent(Instant.now(), "INFO", " ", null, null)
        );
    }
}