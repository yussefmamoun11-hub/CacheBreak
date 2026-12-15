package com.cachebreak.cache;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CacheEntrySnapshotTest {

    @Test
    void storesAllSnapshotFields() {
        CacheEntrySnapshot snapshot = new CacheEntrySnapshot(
                "cache-key",
                "/home",
                200,
                30,
                1,
                "cached response"
        );

        assertEquals("cache-key", snapshot.key());
        assertEquals("/home", snapshot.path());
        assertEquals(200, snapshot.statusCode());
        assertEquals(30, snapshot.remainingTtlSeconds());
        assertEquals(1, snapshot.lruPosition());
        assertEquals("cached response", snapshot.bodyPreview());
    }

    @Test
    void acceptsValidBoundaryValues() {
        CacheEntrySnapshot minimum = new CacheEntrySnapshot(
                "key",
                "/",
                100,
                0,
                1,
                ""
        );

        CacheEntrySnapshot maximum = new CacheEntrySnapshot(
                "key",
                "/home",
                599,
                0,
                1,
                "body"
        );

        assertEquals(100, minimum.statusCode());
        assertEquals(599, maximum.statusCode());
        assertEquals(0, minimum.remainingTtlSeconds());
        assertEquals(1, minimum.lruPosition());
    }

    @Test
    void rejectsNullKey() {
        assertThrows(
                NullPointerException.class,
                () -> new CacheEntrySnapshot(
                        null, "/home", 200, 30, 1, "body"
                )
        );
    }

    @Test
    void rejectsNullPath() {
        assertThrows(
                NullPointerException.class,
                () -> new CacheEntrySnapshot(
                        "key", null, 200, 30, 1, "body"
                )
        );
    }

    @Test
    void rejectsNullBodyPreview() {
        assertThrows(
                NullPointerException.class,
                () -> new CacheEntrySnapshot(
                        "key", "/home", 200, 30, 1, null
                )
        );
    }

    @Test
    void rejectsBlankKey() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        " ", "/home", 200, 30, 1, "body"
                )
        );
    }

    @Test
    void rejectsBlankPath() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        "key", " ", 200, 30, 1, "body"
                )
        );
    }

    @Test
    void rejectsRelativePath() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        "key", "home", 200, 30, 1, "body"
                )
        );
    }

    @Test
    void rejectsStatusCodeBelow100() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        "key", "/home", 99, 30, 1, "body"
                )
        );
    }

    @Test
    void rejectsStatusCodeAbove599() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        "key", "/home", 600, 30, 1, "body"
                )
        );
    }

    @Test
    void rejectsNegativeRemainingTtl() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        "key", "/home", 200, -1, 1, "body"
                )
        );
    }

    @Test
    void rejectsZeroLruPosition() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        "key", "/home", 200, 30, 0, "body"
                )
        );
    }

    @Test
    void rejectsNegativeLruPosition() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheEntrySnapshot(
                        "key", "/home", 200, 30, -1, "body"
                )
        );
    }
}