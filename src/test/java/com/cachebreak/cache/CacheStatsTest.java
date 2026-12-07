package com.cachebreak.cache;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.*;

class CacheStatsTest {

    @Test
    void countersStartAtZero() {
        CacheStats stats = new CacheStats();

        assertEquals(0, stats.totalRequests());
        assertEquals(0, stats.cacheHits());
        assertEquals(0, stats.cacheMisses());
        assertEquals(0, stats.cacheBypasses());
        assertEquals(0, stats.cacheSize());
    }

    @Test
    void recordsCounters() {
        CacheStats stats = new CacheStats();

        stats.recordRequest();
        stats.recordHit();
        stats.recordMiss();
        stats.recordBypass();
        stats.setCacheSize(4);

        assertEquals(1, stats.totalRequests());
        assertEquals(1, stats.cacheHits());
        assertEquals(1, stats.cacheMisses());
        assertEquals(1, stats.cacheBypasses());
        assertEquals(4, stats.cacheSize());
    }

    @Test
    void rejectsNegativeCacheSize() {
        CacheStats stats = new CacheStats();

        assertThrows(
                IllegalArgumentException.class,
                () -> stats.setCacheSize(-1)
        );
    }

    @Test
    void countersAreThreadSafe() throws Exception {
        CacheStats stats = new CacheStats();
        int workers = 8;
        int iterations = 10_000;

        ExecutorService executor =
                Executors.newFixedThreadPool(workers);
        CountDownLatch latch = new CountDownLatch(workers);

        for (int i = 0; i < workers; i++) {
            executor.submit(() -> {
                for (int j = 0; j < iterations; j++) {
                    stats.recordRequest();
                    stats.recordHit();
                    stats.recordMiss();
                    stats.recordBypass();
                }
                latch.countDown();
            });
        }

        latch.await();
        executor.shutdown();

        long expected = (long) workers * iterations;

        assertEquals(expected, stats.totalRequests());
        assertEquals(expected, stats.cacheHits());
        assertEquals(expected, stats.cacheMisses());
        assertEquals(expected, stats.cacheBypasses());
    }
}
