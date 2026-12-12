package com.cachebreak.cache;

import java.util.Objects;

/**
 * Immutable dashboard-facing view of a cached response.
 */
public record CacheEntrySnapshot(
        String key,
        String path,
        int statusCode,
        long remainingTtlSeconds,
        int lruPosition,
        String bodyPreview
) {
    public CacheEntrySnapshot {
        Objects.requireNonNull(key, "key cannot be null");
        Objects.requireNonNull(path, "path cannot be null");
        Objects.requireNonNull(bodyPreview, "bodyPreview cannot be null");

        if (key.isBlank()) {
            throw new IllegalArgumentException("key cannot be blank");
        }
        if (path.isBlank() || !path.startsWith("/")) {
            throw new IllegalArgumentException("path must be an absolute local path");
        }
        if (statusCode < 100 || statusCode > 599) {
            throw new IllegalArgumentException("statusCode must be between 100 and 599");
        }
        if (remainingTtlSeconds < 0) {
            throw new IllegalArgumentException("remainingTtlSeconds cannot be negative");
        }
        if (lruPosition < 1) {
            throw new IllegalArgumentException("lruPosition must be positive");
        }
    }
}