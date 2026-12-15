package com.cachebreak.cache;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.ResponseData;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CacheResultTest {

    private ResponseData response() {
        HeaderBag headers = new HeaderBag();
        headers.add("X-Test", "original");

        return new ResponseData(200, headers, "Hello CacheBreak");
    }

    @Test
    void storesValidResult() {
        CacheResult result = new CacheResult(
                response(), CacheStatus.MISS, "cb1:abc123"
        );

        assertEquals(CacheStatus.MISS, result.status());
        assertEquals("cb1:abc123", result.cacheKey());
        assertEquals(200, result.response().statusCode());
        assertEquals("Hello CacheBreak", result.response().body());
    }

    @Test
    void supportsHitResult() {
        CacheResult result = new CacheResult(
                response(), CacheStatus.HIT, "cb1:abc123"
        );

        assertEquals(CacheStatus.HIT, result.status());
    }

    @Test
    void supportsBypassWithEmptyCacheKey() {
        CacheResult result = new CacheResult(
                response(), CacheStatus.BYPASS, ""
        );

        assertEquals(CacheStatus.BYPASS, result.status());
        assertEquals("", result.cacheKey());
    }

    @Test
    void copiesResponseAtConstruction() {
        ResponseData original = response();

        CacheResult result = new CacheResult(
                original, CacheStatus.MISS, "cb1:key"
        );

        original.headers().set("X-Test", "modified");

        assertEquals(
                "original",
                result.response().headers()
                        .firstValue("X-Test").orElseThrow()
        );
    }

    @Test
    void returnsIndependentResponseOnEveryAccess() {
        CacheResult result = new CacheResult(
                response(), CacheStatus.HIT, "cb1:key"
        );

        ResponseData first = result.response();
        first.headers().set("X-Test", "tampered");

        ResponseData second = result.response();

        assertEquals(
                "original",
                second.headers().firstValue("X-Test").orElseThrow()
        );
    }

    @Test
    void rejectsNullArguments() {
        assertThrows(
                NullPointerException.class,
                () -> new CacheResult(null, CacheStatus.HIT, "key")
        );

        assertThrows(
                NullPointerException.class,
                () -> new CacheResult(response(), null, "key")
        );

        assertThrows(
                NullPointerException.class,
                () -> new CacheResult(response(), CacheStatus.HIT, null)
        );
    }

    @Test
    void rejectsEmptyKeyForHitAndMiss() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheResult(response(), CacheStatus.HIT, "")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheResult(response(), CacheStatus.MISS, "")
        );
    }
}