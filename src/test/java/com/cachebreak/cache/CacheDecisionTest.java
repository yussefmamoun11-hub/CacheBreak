package com.cachebreak.cache;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CacheDecisionTest {

    @Test
    void acceptsValidCacheableDecision() {
        CacheDecision decision = new CacheDecision(
                true,
                Duration.ofSeconds(30),
                Set.of("X-Forwarded-Host"),
                Set.of("theme"),
                true
        );

        assertTrue(decision.cacheable());
        assertEquals(Duration.ofSeconds(30), decision.ttl());
        assertTrue(decision.sharedCacheAllowed());
    }

    @Test
    void rejectsZeroTtlForCacheableDecision() {
        assertThrows(IllegalArgumentException.class, () ->
                new CacheDecision(
                        true, Duration.ZERO, Set.of(), Set.of(), true
                )
        );
    }

    @Test
    void rejectsNegativeTtlForCacheableDecision() {
        assertThrows(IllegalArgumentException.class, () ->
                new CacheDecision(
                        true, Duration.ofSeconds(-1),
                        Set.of(), Set.of(), true
                )
        );
    }

    @Test
    void rejectsCacheableDecisionWithoutSharedCaching() {
        assertThrows(IllegalArgumentException.class, () ->
                new CacheDecision(
                        true, Duration.ofSeconds(30),
                        Set.of(), Set.of(), false
                )
        );
    }

    @Test
    void makesVarySetsImmutable() {
        java.util.HashSet<String> headers =
                new java.util.HashSet<>(Set.of("X-Test"));

        CacheDecision decision = new CacheDecision(
                true, Duration.ofSeconds(30),
                headers, Set.of("theme"), true
        );

        headers.add("X-Other");

        assertEquals(Set.of("X-Test"), decision.varyHeaders());
        assertThrows(
                UnsupportedOperationException.class,
                () -> decision.varyHeaders().add("X-New")
        );
    }

    @Test
    void allowsNonCacheableDecisionWithZeroTtl() {
        CacheDecision decision = new CacheDecision(
                false, Duration.ZERO, Set.of(), Set.of(), false
        );

        assertFalse(decision.cacheable());
    }

    @Test
    void rejectsNullTtl() {
        assertThrows(NullPointerException.class, () ->
                new CacheDecision(
                        true, null, Set.of(), Set.of(), true
                )
        );
    }

    @Test
    void rejectsNullVaryHeaders() {
        assertThrows(NullPointerException.class, () ->
                new CacheDecision(
                        true, Duration.ofSeconds(30),
                        null, Set.of(), true
                )
        );
    }

    @Test
    void rejectsNullVaryQueryParameters() {
        assertThrows(NullPointerException.class, () ->
                new CacheDecision(
                        true, Duration.ofSeconds(30),
                        Set.of(), null, true
                )
        );
    }
}
