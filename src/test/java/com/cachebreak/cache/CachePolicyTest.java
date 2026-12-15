package com.cachebreak.cache;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.RequestData;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CachePolicyTest {

    private final CachePolicy policy = new CachePolicy();

    private RequestData request(String method, String path) {
        return new RequestData(
                method, path, Map.of(), new HeaderBag(), ""
        );
    }

    @Test
    void homeIsCacheableInVulnerableMode() {
        CacheDecision result = policy.evaluate(
                request("GET", "/home"),
                SecurityMode.VULNERABLE
        );

        assertTrue(result.cacheable());
        assertEquals(Duration.ofSeconds(30), result.ttl());
        assertTrue(result.varyHeaders().isEmpty());
        assertTrue(result.varyQueryParameters().isEmpty());
        assertTrue(result.sharedCacheAllowed());
    }

    @Test
    void homeIsCacheableInSecureMode() {
        assertTrue(policy.evaluate(
                request("GET", "/home"),
                SecurityMode.SECURE
        ).cacheable());
    }

    @Test
    void reflectIgnoresHostHeaderInVulnerableMode() {
        CacheDecision result = policy.evaluate(
                request("GET", "/reflect"),
                SecurityMode.VULNERABLE
        );

        assertTrue(result.cacheable());
        assertFalse(result.varyHeaders()
                .contains("X-Forwarded-Host"));
    }

    @Test
    void reflectVariesHostHeaderInSecureMode() {
        CacheDecision result = policy.evaluate(
                request("GET", "/reflect"),
                SecurityMode.SECURE
        );

        assertTrue(result.cacheable());
        assertTrue(result.varyHeaders()
                .contains("X-Forwarded-Host"));
    }

    @Test
    void reflectQueryIgnoresThemeInVulnerableMode() {
        CacheDecision result = policy.evaluate(
                request("GET", "/reflect-query"),
                SecurityMode.VULNERABLE
        );

        assertTrue(result.cacheable());
        assertFalse(result.varyQueryParameters()
                .contains("theme"));
    }

    @Test
    void reflectQueryVariesThemeInSecureMode() {
        CacheDecision result = policy.evaluate(
                request("GET", "/reflect-query"),
                SecurityMode.SECURE
        );

        assertTrue(result.cacheable());
        assertTrue(result.varyQueryParameters()
                .contains("theme"));
    }

    @Test
    void accountIsNeverShared() {
        for (SecurityMode mode : SecurityMode.values()) {
            CacheDecision result = policy.evaluate(
                    request("GET", "/account"), mode
            );

            assertFalse(result.cacheable());
            assertFalse(result.sharedCacheAllowed());
            assertEquals(Duration.ZERO, result.ttl());
        }
    }

    @Test
    void postRequestIsBypassed() {
        CacheDecision result = policy.evaluate(
                request("POST", "/home"),
                SecurityMode.SECURE
        );

        assertFalse(result.cacheable());
        assertEquals(Duration.ZERO, result.ttl());
    }

    @Test
    void unknownRouteIsBypassed() {
        CacheDecision result = policy.evaluate(
                request("GET", "/unknown"),
                SecurityMode.SECURE
        );

        assertFalse(result.cacheable());
    }

    @Test
    void rejectsNullRequest() {
        assertThrows(
                NullPointerException.class,
                () -> policy.evaluate(null, SecurityMode.SECURE)
        );
    }

    @Test
    void rejectsNullMode() {
        assertThrows(
                NullPointerException.class,
                () -> policy.evaluate(
                        request("GET", "/home"), null
                )
        );
    }
}