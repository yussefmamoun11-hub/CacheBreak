package com.cachebreak.cache;

import com.cachebreak.model.ResponseData;
import com.cachebreak.model.RequestData;
import com.cachebreak.model.TimelineEvent;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Thread-safe public entry point for the CacheBreak cache engine.
 *
 * The MVP deliberately serializes complete request handling, including Origin
 * fetches, so that mode switching, lookup, LRU changes and insertion are atomic.
 */
public final class CacheService {

    private static final int DEFAULT_BODY_PREVIEW_CODE_POINTS = 120;

    private final CacheStore<CacheEntry> cacheStore;
    private final CachePolicy cachePolicy;
    private final CacheKeyBuilder cacheKeyBuilder;
    private final OriginFetcher originFetcher;
    private final Clock clock;
    private final Consumer<TimelineEvent> eventSink;
    private final CacheStats stats;

    private final int bodyPreviewCodePoints;
    private SecurityMode mode;

    public CacheService(
            CacheStore<CacheEntry> cacheStore,
            CachePolicy cachePolicy,
            CacheKeyBuilder cacheKeyBuilder,
            OriginFetcher originFetcher,
            Clock clock
    ) {
        this(
                cacheStore,
                cachePolicy,
                cacheKeyBuilder,
                originFetcher,
                clock,
                SecurityMode.VULNERABLE,
                event -> { },
                DEFAULT_BODY_PREVIEW_CODE_POINTS
        );
    }

    public CacheService(
            CacheStore<CacheEntry> cacheStore,
            CachePolicy cachePolicy,
            CacheKeyBuilder cacheKeyBuilder,
            OriginFetcher originFetcher,
            Clock clock,
            Consumer<TimelineEvent> eventSink
    ) {
        this(
                cacheStore,
                cachePolicy,
                cacheKeyBuilder,
                originFetcher,
                clock,
                SecurityMode.VULNERABLE,
                eventSink,
                DEFAULT_BODY_PREVIEW_CODE_POINTS
        );
    }

    public CacheService(
            CacheStore<CacheEntry> cacheStore,
            CachePolicy cachePolicy,
            CacheKeyBuilder cacheKeyBuilder,
            OriginFetcher originFetcher,
            Clock clock,
            SecurityMode initialMode,
            Consumer<TimelineEvent> eventSink
    ) {
        this(
                cacheStore,
                cachePolicy,
                cacheKeyBuilder,
                originFetcher,
                clock,
                initialMode,
                eventSink,
                DEFAULT_BODY_PREVIEW_CODE_POINTS
        );
    }

    CacheService(
            CacheStore<CacheEntry> cacheStore,
            CachePolicy cachePolicy,
            CacheKeyBuilder cacheKeyBuilder,
            OriginFetcher originFetcher,
            Clock clock,
            SecurityMode initialMode,
            Consumer<TimelineEvent> eventSink,
            int bodyPreviewCodePoints
    ) {
        this.cacheStore = Objects.requireNonNull(cacheStore, "cacheStore cannot be null");
        this.cachePolicy = Objects.requireNonNull(cachePolicy, "cachePolicy cannot be null");
        this.cacheKeyBuilder = Objects.requireNonNull(cacheKeyBuilder, "cacheKeyBuilder cannot be null");
        this.originFetcher = Objects.requireNonNull(originFetcher, "originFetcher cannot be null");
        this.clock = Objects.requireNonNull(clock, "clock cannot be null");
        this.mode = Objects.requireNonNull(initialMode, "initialMode cannot be null");
        this.eventSink = Objects.requireNonNull(eventSink, "eventSink cannot be null");

        if (bodyPreviewCodePoints < 1) {
            throw new IllegalArgumentException("bodyPreviewCodePoints must be positive");
        }

        this.bodyPreviewCodePoints = bodyPreviewCodePoints;
        this.stats = new CacheStats();
        this.stats.setCacheSize(cacheStore.size());
    }

    /**
     * Handles one request and returns HIT, MISS or BYPASS.
     */
    public synchronized CacheResult handle(RequestData request) throws IOException {
        Objects.requireNonNull(request, "request cannot be null");

        stats.recordRequest();
        removeExpiredEntries();

        SecurityMode requestMode = mode;
        CacheDecision decision = cachePolicy.evaluate(request, requestMode);

        if (!decision.cacheable() || !decision.sharedCacheAllowed()) {
            stats.recordBypass();
            ResponseData response = fetchFromOrigin(request, "");
            updateCacheSize();
            return new CacheResult(response, CacheStatus.BYPASS, "");
        }

        String cacheKey = cacheKeyBuilder.build(request, decision);

        Optional<CacheEntry> candidate = cacheStore.peek(cacheKey);
        if (candidate.isPresent()) {
            CacheEntry entry = candidate.orElseThrow();

            if (entry.isExpired(clock.instant())) {
                cacheStore.remove(cacheKey);
                updateCacheSize();
                emit(
                        "CACHE_EXPIRED",
                        "Expired cache entry removed",
                        entry.path(),
                        cacheKey
                );
            } else {
                CacheEntry hit = cacheStore.get(cacheKey).orElseThrow();
                stats.recordHit();
                updateCacheSize();

                emit(
                        "CACHE_HIT",
                        "Response served from cache",
                        request.path(),
                        cacheKey
                );

                return new CacheResult(
                        hit.response(),
                        CacheStatus.HIT,
                        cacheKey
                );
            }
        }

        stats.recordMiss();
        emit(
                "CACHE_MISS",
                "Cacheable request was not present in cache",
                request.path(),
                cacheKey
        );

        ResponseData originResponse = fetchFromOrigin(request, cacheKey);

        if (isSuccessful(originResponse.statusCode())
                && !decision.ttl().isZero()
                && !decision.ttl().isNegative()) {

            CacheEntry newEntry = new CacheEntry(
                    cacheKey,
                    request.path(),
                    originResponse,
                    decision.ttl(),
                    clock
            );

            Optional<CacheEntry> evicted = cacheStore.put(cacheKey, newEntry);

            evicted.ifPresent(entry -> emit(
                    "LRU_EVICTION",
                    "Least recently used cache entry was evicted",
                    entry.path(),
                    entry.cacheKey()
            ));

            updateCacheSize();

            emit(
                    "CACHE_INSERT",
                    "Successful Origin response inserted into cache",
                    request.path(),
                    cacheKey
            );
        } else {
            updateCacheSize();
        }

        return new CacheResult(
                originResponse,
                CacheStatus.MISS,
                cacheKey
        );
    }

    public synchronized void clear() {
        cacheStore.clear();
        stats.setCacheSize(0);
    }

    /**
     * A real mode change clears cached data but preserves cumulative counters.
     */
    public synchronized void setMode(SecurityMode newMode) {
        Objects.requireNonNull(newMode, "mode cannot be null");

        if (mode == newMode) {
            return;
        }

        SecurityMode previousMode = mode;
        mode = newMode;
        cacheStore.clear();
        stats.setCacheSize(0);

        emit(
                "MODE_CHANGED",
                "Security mode changed from " + previousMode + " to " + newMode,
                null,
                null
        );
    }

    public synchronized SecurityMode getMode() {
        return mode;
    }

    /**
     * Returns cumulative counters after removing any expired entries.
     */
    public synchronized CacheStats getStats() {
        removeExpiredEntries();
        return stats;
    }

    /**
     * Returns immutable MRU-to-LRU dashboard snapshots.
     */
    public synchronized List<CacheEntrySnapshot> getEntries() {
        removeExpiredEntries();

        Instant now = clock.instant();
        List<CacheEntrySnapshot> snapshots = new ArrayList<>();
        List<CacheStore.Entry<CacheEntry>> entries =
                cacheStore.snapshotEntries();

        int position = 1;
        for (CacheStore.Entry<CacheEntry> stored : entries) {
            CacheEntry entry = stored.value();
            long remainingSeconds = remainingTtlSeconds(now, entry.expiresAt());
            ResponseData response = entry.response();

            snapshots.add(new CacheEntrySnapshot(
                    entry.cacheKey(),
                    entry.path(),
                    response.statusCode(),
                    remainingSeconds,
                    position++,
                    bodyPreview(response.body())
            ));
        }

        return List.copyOf(snapshots);
    }

    private void removeExpiredEntries() {
        Instant now = clock.instant();

        for (CacheStore.Entry<CacheEntry> stored : cacheStore.snapshotEntries()) {
            CacheEntry entry = stored.value();

            if (entry.isExpired(now)) {
                cacheStore.remove(stored.key());
                emit(
                        "CACHE_EXPIRED",
                        "Expired cache entry removed during cleanup",
                        entry.path(),
                        entry.cacheKey()
                );
            }
        }

        updateCacheSize();
    }

    private ResponseData fetchFromOrigin(
            RequestData request,
            String cacheKey
    ) throws IOException {
        emit(
                "ORIGIN_REQUEST",
                "Forwarding request to Origin",
                request.path(),
                cacheKey.isEmpty() ? null : cacheKey
        );

        try {
            ResponseData response = Objects.requireNonNull(
                    originFetcher.fetch(request),
                    "OriginFetcher returned null response"
            );

            emit(
                    "ORIGIN_RESPONSE",
                    "Origin returned HTTP " + response.statusCode(),
                    request.path(),
                    cacheKey.isEmpty() ? null : cacheKey
            );

            return response;
        } catch (IOException | RuntimeException exception) {
            emit(
                    "ERROR",
                    "Origin fetch failed: " + exception.getMessage(),
                    request.path(),
                    cacheKey.isEmpty() ? null : cacheKey
            );
            throw exception;
        }
    }

    private void emit(
            String type,
            String description,
            String path,
            String cacheKey
    ) {
        eventSink.accept(new TimelineEvent(
                clock.instant(),
                type,
                description,
                path,
                cacheKey
        ));
    }

    private void updateCacheSize() {
        stats.setCacheSize(cacheStore.size());
    }

    private static boolean isSuccessful(int statusCode) {
        return statusCode >= 200 && statusCode < 300;
    }

    private static long remainingTtlSeconds(Instant now, Instant expiresAt) {
        Duration remaining = Duration.between(now, expiresAt);
        if (remaining.isZero() || remaining.isNegative()) {
            return 0;
        }

        long seconds = remaining.getSeconds();
        return remaining.getNano() > 0 ? seconds + 1 : seconds;
    }

    private String bodyPreview(String body) {
        int codePoints = body.codePointCount(0, body.length());
        if (codePoints <= bodyPreviewCodePoints) {
            return body;
        }

        int endIndex = body.offsetByCodePoints(0, bodyPreviewCodePoints);
        return body.substring(0, endIndex);
    }
}