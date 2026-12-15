package com.cachebreak.cache;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.ResponseData;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class CacheEntryTest {

    private static final Instant NOW =
            Instant.parse("2026-12-12T18:00:00Z");

    private static final Clock CLOCK =
            Clock.fixed(NOW, ZoneOffset.UTC);

    private ResponseData sampleResponse() {
        HeaderBag headers = new HeaderBag();
        headers.add("Content-Type", "text/plain");
        headers.add("X-Test", "original");

        return new ResponseData(200, headers, "CacheBreak Response");
    }

    private CacheEntry createEntry() {
        return new CacheEntry(
                "GET:/home",
                "/home",
                sampleResponse(),
                Duration.ofSeconds(30),
                CLOCK
        );
    }

    @Test
    void storesCacheKeyAndPath() {
        CacheEntry entry = createEntry();

        assertEquals("GET:/home", entry.cacheKey());
        assertEquals("/home", entry.path());
    }

    @Test
    void storesResponseData() {
        CacheEntry entry = createEntry();

        ResponseData response = entry.response();

        assertEquals(200, response.statusCode());
        assertEquals("CacheBreak Response", response.body());
        assertEquals(
                "text/plain",
                response.headers().firstValue("Content-Type").orElseThrow()
        );
    }

    @Test
    void recordsCreationTimeUsingInjectedClock() {
        CacheEntry entry = createEntry();

        assertEquals(NOW, entry.createdAt());
    }

    @Test
    void calculatesExpirationTimeCorrectly() {
        CacheEntry entry = createEntry();

        assertEquals(
                NOW.plusSeconds(30),
                entry.expiresAt()
        );
    }

    @Test
    void remainsValidBeforeExpiration() {
        CacheEntry entry = createEntry();

        assertFalse(entry.isExpired(NOW.plusSeconds(29)));
    }

    @Test
    void expiresExactlyAtExpirationBoundary() {
        CacheEntry entry = createEntry();

        assertTrue(entry.isExpired(NOW.plusSeconds(30)));
    }

    @Test
    void expiresAfterExpiration() {
        CacheEntry entry = createEntry();

        assertTrue(entry.isExpired(NOW.plusSeconds(31)));
    }

    @Test
    void supportsThirtySecondTtl() {
        CacheEntry entry = createEntry();

        assertEquals(
                Duration.ofSeconds(30),
                Duration.between(entry.createdAt(), entry.expiresAt())
        );
    }

    @Test
    void doesNotDependOnOriginalResponseHeaders() {
        ResponseData original = sampleResponse();

        CacheEntry entry = new CacheEntry(
                "GET:/home",
                "/home",
                original,
                Duration.ofSeconds(30),
                CLOCK
        );

        original.headers().set("X-Test", "modified");

        assertEquals(
                "original",
                entry.response().headers()
                        .firstValue("X-Test").orElseThrow()
        );
    }

    @Test
    void returnedResponseCannotModifyInternalCacheData() {
        CacheEntry entry = createEntry();

        ResponseData firstRead = entry.response();
        firstRead.headers().set("X-Test", "tampered");

        ResponseData secondRead = entry.response();

        assertEquals(
                "original",
                secondRead.headers()
                        .firstValue("X-Test").orElseThrow()
        );
    }

    @Test
    void rejectsNullArguments() {
        assertThrows(
                NullPointerException.class,
                () -> new CacheEntry(
                        null, "/home", sampleResponse(),
                        Duration.ofSeconds(30), CLOCK
                )
        );

        assertThrows(
                NullPointerException.class,
                () -> new CacheEntry(
                        "key", null, sampleResponse(),
                        Duration.ofSeconds(30), CLOCK
                )
        );

        assertThrows(
                NullPointerException.class,
                () -> new CacheEntry(
                        "key", "/home", null,
                        Duration.ofSeconds(30), CLOCK
                )
        );

        assertThrows(
                NullPointerException.class,
                () -> new CacheEntry(
                        "key", "/home", sampleResponse(),
                        null, CLOCK
                )
        );
    }

    @Test
    void rejectsInvalidTtl() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntry(
                        "key", "/home", sampleResponse(),
                        Duration.ZERO, CLOCK
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntry(
                        "key", "/home", sampleResponse(),
                        Duration.ofSeconds(-1), CLOCK
                )
        );
    }

    @Test
    void rejectsInvalidKeyAndPath() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntry(
                        " ", "/home", sampleResponse(),
                        Duration.ofSeconds(30), CLOCK
                )
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntry(
                        "key", "home", sampleResponse(),
                        Duration.ofSeconds(30), CLOCK
                )
        );
    }

    @Test
    void expiresUsingInjectedClock() {
        CacheEntry entry = createEntry();

        assertFalse(entry.isExpired());
    }
}