package com.cachebreak.cache;

import com.cachebreak.model.ResponseData;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * Immutable, defensively copied HTTP response cache entry.
 */
public final class CacheEntry {

    private final String cacheKey;
    private final String path;
    private final ResponseData response;
    private final Instant createdAt;
    private final Instant expiresAt;
    private final Clock clock;

    public CacheEntry(
            String cacheKey,
            String path,
            ResponseData response,
            Duration ttl,
            Clock clock
    ) {
        Objects.requireNonNull(cacheKey, "cacheKey cannot be null");
        Objects.requireNonNull(path, "path cannot be null");
        Objects.requireNonNull(response, "response cannot be null");
        Objects.requireNonNull(ttl, "ttl cannot be null");
        Objects.requireNonNull(clock, "clock cannot be null");

        if (cacheKey.isBlank()) {
            throw new IllegalArgumentException("Cache key cannot be blank");
        }

        if (path.isBlank() || !path.startsWith("/")) {
            throw new IllegalArgumentException(
                    "Path must be a non-empty absolute local path"
            );
        }

        if (ttl.isZero() || ttl.isNegative()) {
            throw new IllegalArgumentException(
                    "TTL must be positive"
            );
        }

        this.cacheKey = cacheKey;
        this.path = path;
        this.response = copyResponse(response);
        this.clock = clock;

        this.createdAt = clock.instant();
        this.expiresAt = createdAt.plus(ttl);
    }

    public String cacheKey() {
        return cacheKey;
    }

    public String path() {
        return path;
    }

    /**
     * Returns an independent ResponseData instance.
     */
    public ResponseData response() {
        return copyResponse(response);
    }

    public Instant createdAt() {
        return createdAt;
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public boolean isExpired() {
        return isExpired(clock.instant());
    }

    /**
     * Expiration occurs exactly when now >= expiresAt.
     */
    public boolean isExpired(Instant now) {
        Objects.requireNonNull(now, "now cannot be null");
        return !now.isBefore(expiresAt);
    }

    private static ResponseData copyResponse(ResponseData source) {
        return new ResponseData(
                source.statusCode(),
                source.headers().copy(),
                source.body()
        );
    }
}