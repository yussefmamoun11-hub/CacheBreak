package com.cachebreak.logging;

import com.cachebreak.model.TimelineEvent;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class TimelineLoggerTest {

    @Test
    void shouldRecordEvent() {
        TimelineLogger logger = new TimelineLogger();

        TimelineEvent event = logger.log(
                "CACHE_HIT",
                "Cached response served",
                "/home",
                "GET:/home"
        );

        assertNotNull(event.timestamp());
        assertEquals("CACHE_HIT", event.type());
        assertEquals(1, logger.size());
    }

    @Test
    void shouldPreserveInsertionOrder() {
        TimelineLogger logger = new TimelineLogger();

        logger.log("FIRST", "First event", "/", null);
        logger.log("SECOND", "Second event", "/home", null);
        logger.log("THIRD", "Third event", "/reflect", null);

        List<TimelineEvent> events = logger.getEvents();

        assertEquals(3, events.size());
        assertEquals("FIRST", events.get(0).type());
        assertEquals("SECOND", events.get(1).type());
        assertEquals("THIRD", events.get(2).type());
    }

    @Test
    void shouldAcceptExistingEvent() {
        TimelineLogger logger = new TimelineLogger();

        TimelineEvent event = new TimelineEvent(
                Instant.parse("2026-12-06T18:00:00Z"),
                "ORIGIN_REQUEST",
                "Origin request received",
                "/home",
                null
        );

        logger.add(event);

        assertEquals(1, logger.size());
        assertEquals(event, logger.getEvents().get(0));
    }

    @Test
    void shouldReturnImmutableSnapshot() {
        TimelineLogger logger = new TimelineLogger();
        logger.log("INFO", "Test event", "/", null);

        List<TimelineEvent> snapshot = logger.getEvents();

        assertThrows(
                UnsupportedOperationException.class,
                () -> snapshot.add(new TimelineEvent(
                        Instant.now(), "OTHER", "Another event", null, null
                ))
        );
    }

    @Test
    void snapshotShouldNotChangeWhenLoggerChanges() {
        TimelineLogger logger = new TimelineLogger();
        logger.log("FIRST", "First event", "/", null);

        List<TimelineEvent> snapshot = logger.getEvents();

        logger.log("SECOND", "Second event", "/", null);

        assertEquals(1, snapshot.size());
        assertEquals(2, logger.size());
    }

    @Test
    void shouldClearAllEvents() {
        TimelineLogger logger = new TimelineLogger();

        logger.log("FIRST", "First event", "/", null);
        logger.log("SECOND", "Second event", "/", null);
        logger.clear();

        assertEquals(0, logger.size());
        assertTrue(logger.getEvents().isEmpty());
    }

    @Test
    void shouldRejectNullEvent() {
        TimelineLogger logger = new TimelineLogger();

        assertThrows(NullPointerException.class, () -> logger.add(null));
        assertEquals(0, logger.size());
    }

    @Test
    void shouldSupportConcurrentWrites() {
        TimelineLogger logger = new TimelineLogger();

        IntStream.range(0, 8)
                .parallel()
                .forEach(index -> {
                    for (int event = 0; event < 100; event++) {
                        logger.log(
                                "CONCURRENT_TEST",
                                "Event " + index + "-" + event,
                                "/test",
                                null
                        );
                    }
                });

        assertEquals(800, logger.size());
        assertEquals(800, logger.getEvents().size());
    }
}