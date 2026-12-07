package com.cachebreak.cache;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;

public record CacheDecision(
        boolean cacheable,
        Duration ttl,
        Set<String> varyHeaders,
        Set<String> varyQueryParameters,
        boolean sharedCacheAllowed
) {
    public CacheDecision {
        Objects.requireNonNull(ttl, "TTL cannot be null");
        Objects.requireNonNull(varyHeaders, "Vary headers cannot be null");
        Objects.requireNonNull(
                varyQueryParameters,
                "Vary query parameters cannot be null"
        );

        if (cacheable && (ttl.isZero() || ttl.isNegative())) {
            throw new IllegalArgumentException(
                    "Cacheable decisions require a positive TTL"
            );
        }

        if (cacheable && !sharedCacheAllowed) {
            throw new IllegalArgumentException(
                    "Cacheable responses must allow shared caching"
            );
        }

        varyHeaders = Set.copyOf(varyHeaders);
        varyQueryParameters = Set.copyOf(varyQueryParameters);
    }
}
