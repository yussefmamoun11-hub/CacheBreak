package com.cachebreak.cache;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.RequestData;
import com.cachebreak.model.ResponseData;
import com.cachebreak.model.TimelineEvent;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CacheServiceTimelineTest {

    private static final Instant START =
            Instant.parse("2026-12-12T18:00:00Z");

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> current;
        private final ZoneId zone;

        private MutableClock(Instant initial) {
            this(new AtomicReference<>(initial), ZoneOffset.UTC);
        }

        private MutableClock(
                AtomicReference<Instant> current,
                ZoneId zone
        ) {
            this.current = current;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId newZone) {
            return new MutableClock(current, newZone);
        }

        @Override
        public Instant instant() {
            return current.get();
        }

        void advance(Duration duration) {
            current.updateAndGet(value -> value.plus(duration));
        }
    }

    private static ResponseData response(int status, String body) {
        HeaderBag headers = new HeaderBag();
        headers.add("Content-Type", "text/plain");

        return new ResponseData(status, headers, body);
    }

    private static RequestData request(String path) {
        return new RequestData(
                "GET",
                path,
                Map.of(),
                new HeaderBag(),
                ""
        );
    }

    private static CacheService createService(
            int capacity,
            Clock clock,
            OriginFetcher fetcher,
            List<TimelineEvent> events
    ) {
        return new CacheService(
                new CacheStore<>(capacity),
                new CachePolicy(),
                new CacheKeyBuilder(),
                fetcher,
                clock,
                SecurityMode.VULNERABLE,
                events::add
        );
    }

    @Test
    void recordsMissOriginAndInsertEventsInOrder() throws IOException {
        MutableClock clock = new MutableClock(START);
        List<TimelineEvent> events = new ArrayList<>();

        CacheService service = createService(
                10,
                clock,
                request -> response(200, "origin response"),
                events
        );

        service.handle(request("/home"));

        assertEquals(
                List.of(
                        "CACHE_MISS",
                        "ORIGIN_REQUEST",
                        "ORIGIN_RESPONSE",
                        "CACHE_INSERT"
                ),
                events.stream().map(TimelineEvent::type).toList()
        );

        assertTrue(events.stream().allMatch(
                event -> event.timestamp().equals(START)
        ));
    }

    @Test
    void recordsCacheExpiredEventWhenTtlExpires() throws IOException {
        MutableClock clock = new MutableClock(START);
        List<TimelineEvent> events = new ArrayList<>();

        CacheService service = createService(
                10,
                clock,
                request -> response(200, "body"),
                events
        );

        service.handle(request("/home"));

        clock.advance(Duration.ofSeconds(30));

        service.handle(request("/home"));

        TimelineEvent expired = events.stream()
                .filter(event -> event.type().equals("CACHE_EXPIRED"))
                .findFirst()
                .orElseThrow();

        assertEquals("/home", expired.path());
        assertNotNull(expired.cacheKey());
        assertFalse(expired.cacheKey().isBlank());
    }

    @Test
    void recordsLruEvictionEvent() throws IOException {
        MutableClock clock = new MutableClock(START);
        List<TimelineEvent> events = new ArrayList<>();

        CacheService service = createService(
                1,
                clock,
                request -> response(200, "body"),
                events
        );

        service.handle(request("/home"));
        service.handle(request("/reflect"));

        TimelineEvent eviction = events.stream()
                .filter(event -> event.type().equals("LRU_EVICTION"))
                .findFirst()
                .orElseThrow();

        assertEquals("/home", eviction.path());
        assertNotNull(eviction.cacheKey());
    }

    @Test
    void recordsErrorWhenOriginThrowsIOException() {
        MutableClock clock = new MutableClock(START);
        List<TimelineEvent> events = new ArrayList<>();

        CacheService service = createService(
                10,
                clock,
                request -> {
                    throw new IOException("origin offline");
                },
                events
        );

        assertThrows(
                IOException.class,
                () -> service.handle(request("/home"))
        );

        assertTrue(events.stream()
                .anyMatch(event -> event.type().equals("ORIGIN_REQUEST")));

        assertTrue(events.stream()
                .anyMatch(event -> event.type().equals("ERROR")));

        assertFalse(events.stream()
                .anyMatch(event -> event.type().equals("ORIGIN_RESPONSE")));

        TimelineEvent error = events.stream()
                .filter(event -> event.type().equals("ERROR"))
                .findFirst()
                .orElseThrow();

        assertEquals("/home", error.path());
        assertNotNull(error.cacheKey());
        assertEquals(START, error.timestamp());
    }

    @Test
    void bypassOriginEventsHaveNoCacheKey() throws IOException {
        MutableClock clock = new MutableClock(START);
        List<TimelineEvent> events = new ArrayList<>();

        CacheService service = createService(
                10,
                clock,
                request -> response(200, "account"),
                events
        );

        CacheResult result = service.handle(request("/account"));

        assertEquals(CacheStatus.BYPASS, result.status());

        TimelineEvent originRequest = events.stream()
                .filter(event -> event.type().equals("ORIGIN_REQUEST"))
                .findFirst()
                .orElseThrow();

        TimelineEvent originResponse = events.stream()
                .filter(event -> event.type().equals("ORIGIN_RESPONSE"))
                .findFirst()
                .orElseThrow();

        assertEquals("/account", originRequest.path());
        assertEquals("/account", originResponse.path());
        assertNull(originRequest.cacheKey());
        assertNull(originResponse.cacheKey());
    }
}