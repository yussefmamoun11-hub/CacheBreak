package com.cachebreak.cache;

import com.cachebreak.model.RequestData;

import java.time.Duration;
import java.util.Objects;
import java.util.Set;

public final class CachePolicy {

    private static final Duration DEFAULT_TTL =
            Duration.ofSeconds(30);

    public CacheDecision evaluate(
            RequestData request,
            SecurityMode mode
    ) {
        Objects.requireNonNull(request, "request cannot be null");
        Objects.requireNonNull(mode, "mode cannot be null");

        if (!"GET".equals(request.method())) {
            return bypass();
        }

        return switch (request.path()) {
            case "/home" -> cacheable(Set.of(), Set.of());

            case "/reflect" -> mode == SecurityMode.SECURE
                    ? cacheable(Set.of("X-Forwarded-Host"), Set.of())
                    : cacheable(Set.of(), Set.of());

            case "/reflect-query" -> mode == SecurityMode.SECURE
                    ? cacheable(Set.of(), Set.of("theme"))
                    : cacheable(Set.of(), Set.of());

            case "/account" -> bypass();

            default -> bypass();
        };
    }

    private CacheDecision cacheable(
            Set<String> varyHeaders,
            Set<String> varyQueryParameters
    ) {
        return new CacheDecision(
                true,
                DEFAULT_TTL,
                varyHeaders,
                varyQueryParameters,
                true
        );
    }

    private CacheDecision bypass() {
        return new CacheDecision(
                false,
                Duration.ZERO,
                Set.of(),
                Set.of(),
                false
        );
    }
}