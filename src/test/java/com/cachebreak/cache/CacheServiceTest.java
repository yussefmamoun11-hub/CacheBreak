package com.cachebreak.cache;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.RequestData;
import com.cachebreak.model.ResponseData;
import com.cachebreak.model.TimelineEvent;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.jupiter.api.Assertions.*;

class CacheServiceTest {

    private static final Instant START =
            Instant.parse("2026-12-12T18:00:00Z");

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> current;
        private final ZoneId zone;

        private MutableClock(Instant initial) {
            this(new AtomicReference<>(initial), ZoneOffset.UTC);
        }

        private MutableClock(AtomicReference<Instant> current, ZoneId zone) {
            this.current = current;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId newZone) {
            return new MutableClock(current, newZone);
        }

        @Override
        public Instant instant() {
            return current.get();
        }

        void advance(Duration duration) {
            current.updateAndGet(value -> value.plus(duration));
        }
    }

    private static final class Fixture {
        final MutableClock clock = new MutableClock(START);
        final AtomicInteger originCalls = new AtomicInteger();
        final AtomicReference<ResponseData> originResponse =
                new AtomicReference<>(response(200, "origin-body"));
        final List<TimelineEvent> events = new ArrayList<>();
        final CacheStore<CacheEntry> store;
        final CacheService service;

        Fixture(int capacity) {
            this(capacity, SecurityMode.VULNERABLE);
        }

        Fixture(int capacity, SecurityMode mode) {
            store = new CacheStore<>(capacity);

            OriginFetcher fetcher = request -> {
                originCalls.incrementAndGet();
                return originResponse.get();
            };

            service = new CacheService(
                    store,
                    new CachePolicy(),
                    new CacheKeyBuilder(),
                    fetcher,
                    clock,
                    mode,
                    events::add
            );
        }
    }

    private static ResponseData response(int status, String body) {
        HeaderBag headers = new HeaderBag();
        headers.add("Content-Type", "text/plain");
        headers.add("X-Origin", "original");
        return new ResponseData(status, headers, body);
    }

    private static RequestData request(String path) {
        return new RequestData(
                "GET", path, Map.of(), new HeaderBag(), ""
        );
    }

    @Test
    void firstRequestIsMissAndSecondRequestIsHit() throws IOException {
        Fixture fixture = new Fixture(10);

        CacheResult first = fixture.service.handle(request("/home"));
        CacheResult second = fixture.service.handle(request("/home"));

        assertEquals(CacheStatus.MISS, first.status());
        assertEquals(CacheStatus.HIT, second.status());
        assertEquals(1, fixture.originCalls.get());
        assertEquals(2, fixture.service.getStats().totalRequests());
        assertEquals(1, fixture.service.getStats().cacheMisses());
        assertEquals(1, fixture.service.getStats().cacheHits());
        assertEquals(1, fixture.service.getStats().cacheSize());
    }

    @Test
    void removesAllExpiredEntriesBeforeProcessingBypass() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.service.handle(request("/reflect"));
        assertEquals(2, fixture.store.size());

        fixture.clock.advance(Duration.ofSeconds(31));
        fixture.service.handle(request("/account"));

        assertEquals(0, fixture.store.size());
        assertEquals(1, fixture.service.getStats().cacheBypasses());
        assertEquals(0, fixture.service.getStats().cacheSize());
    }
    @Test
    void bypassAlwaysCallsOriginAndNeverStores() throws IOException {
        Fixture fixture = new Fixture(10);

        CacheResult first = fixture.service.handle(request("/account"));
        CacheResult second = fixture.service.handle(request("/account"));

        assertEquals(CacheStatus.BYPASS, first.status());
        assertEquals(CacheStatus.BYPASS, second.status());
        assertEquals("", first.cacheKey());
        assertEquals(2, fixture.originCalls.get());
        assertEquals(2, fixture.service.getStats().cacheBypasses());
        assertEquals(0, fixture.service.getStats().cacheSize());
    }

    @Test
    void postRequestIsBypassed() throws IOException {
        Fixture fixture = new Fixture(10);
        RequestData post = new RequestData(
                "POST", "/home", Map.of(), new HeaderBag(), "payload"
        );

        CacheResult result = fixture.service.handle(post);

        assertEquals(CacheStatus.BYPASS, result.status());
        assertEquals(1, fixture.originCalls.get());
        assertEquals(0, fixture.service.getStats().cacheSize());
    }

    @Test
    void unknownRouteIsBypassed() throws IOException {
        Fixture fixture = new Fixture(10);

        CacheResult result = fixture.service.handle(request("/not-approved"));

        assertEquals(CacheStatus.BYPASS, result.status());
        assertEquals(1, fixture.originCalls.get());
        assertEquals(0, fixture.service.getStats().cacheSize());
    }

    @Test
    void non2xxOriginResponseIsNotCached() throws IOException {
        Fixture fixture = new Fixture(10);
        fixture.originResponse.set(response(404, "not found"));

        CacheResult first = fixture.service.handle(request("/home"));
        CacheResult second = fixture.service.handle(request("/home"));

        assertEquals(CacheStatus.MISS, first.status());
        assertEquals(404, first.response().statusCode());
        assertEquals(CacheStatus.MISS, second.status());
        assertEquals(2, fixture.originCalls.get());
        assertEquals(0, fixture.service.getStats().cacheSize());
    }

    @Test
    void originIOExceptionPropagatesWithoutCreatingEntry() {
        AtomicInteger calls = new AtomicInteger();
        CacheStore<CacheEntry> store = new CacheStore<>(10);

        CacheService service = new CacheService(
                store,
                new CachePolicy(),
                new CacheKeyBuilder(),
                request -> {
                    calls.incrementAndGet();
                    throw new IOException("origin offline");
                },
                Clock.fixed(START, ZoneOffset.UTC)
        );

        assertThrows(
                IOException.class,
                () -> service.handle(request("/home"))
        );

        assertEquals(1, calls.get());
        assertEquals(0, store.size());
        assertEquals(1, service.getStats().cacheMisses());
        assertEquals(0, service.getStats().cacheSize());
    }

    @Test
    void ttlExpiresAtExactBoundaryAndRequestIsRefetched() throws IOException {
        Fixture fixture = new Fixture(10);

        assertEquals(
                CacheStatus.MISS,
                fixture.service.handle(request("/home")).status()
        );

        fixture.clock.advance(Duration.ofSeconds(30));

        assertEquals(
                CacheStatus.MISS,
                fixture.service.handle(request("/home")).status()
        );

        assertEquals(2, fixture.originCalls.get());
        assertEquals(2, fixture.service.getStats().cacheMisses());
        assertEquals(1, fixture.service.getStats().cacheSize());
    }

    @Test
    void getEntriesRemovesExpiredEntries() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.clock.advance(Duration.ofSeconds(30));

        assertTrue(fixture.service.getEntries().isEmpty());
        assertEquals(0, fixture.service.getStats().cacheSize());
    }

    @Test
    void getStatsRemovesExpiredEntries() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.clock.advance(Duration.ofSeconds(31));

        assertEquals(0, fixture.service.getStats().cacheSize());
        assertTrue(fixture.service.getEntries().isEmpty());
    }

    @Test
    void lruEvictionRemovesLeastRecentlyUsedEntry() throws IOException {
        Fixture fixture = new Fixture(2, SecurityMode.SECURE);

        fixture.service.handle(request("/home"));
        fixture.service.handle(request("/reflect"));
        fixture.service.handle(request("/home")); // /home becomes MRU
        fixture.service.handle(request("/reflect-query")); // evicts /reflect

        List<CacheEntrySnapshot> entries = fixture.service.getEntries();

        assertEquals(2, entries.size());
        assertEquals("/reflect-query", entries.get(0).path());
        assertEquals("/home", entries.get(1).path());
        assertEquals(1, entries.get(0).lruPosition());
        assertEquals(2, entries.get(1).lruPosition());
        assertEquals(2, fixture.service.getStats().cacheSize());
    }

    @Test
    void snapshotsAreOrderedFromMruToLru() throws IOException {
        Fixture fixture = new Fixture(3);

        fixture.service.handle(request("/home"));
        fixture.service.handle(request("/reflect"));
        fixture.service.handle(request("/reflect-query"));
        fixture.service.handle(request("/home"));

        List<CacheEntrySnapshot> entries = fixture.service.getEntries();

        assertEquals(
                List.of("/home", "/reflect-query", "/reflect"),
                entries.stream().map(CacheEntrySnapshot::path).toList()
        );
    }

    @Test
    void modeSwitchClearsCacheAndPreservesCounters() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.service.handle(request("/home"));

        fixture.service.setMode(SecurityMode.SECURE);

        assertEquals(SecurityMode.SECURE, fixture.service.getMode());
        assertEquals(0, fixture.service.getStats().cacheSize());
        assertEquals(2, fixture.service.getStats().totalRequests());
        assertEquals(1, fixture.service.getStats().cacheMisses());
        assertEquals(1, fixture.service.getStats().cacheHits());
    }

    @Test
    void settingSameModeDoesNotClearCache() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.service.setMode(SecurityMode.VULNERABLE);

        assertEquals(1, fixture.service.getStats().cacheSize());
    }

    @Test
    void clearRemovesEntriesButPreservesCounters() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.service.handle(request("/home"));
        fixture.service.clear();

        assertEquals(0, fixture.service.getStats().cacheSize());
        assertEquals(2, fixture.service.getStats().totalRequests());
        assertEquals(1, fixture.service.getStats().cacheMisses());
        assertEquals(1, fixture.service.getStats().cacheHits());
    }

    @Test
    void hitResponseIsIndependentFromCachedHeaders() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        CacheResult hit = fixture.service.handle(request("/home"));

        hit.response().headers().set("X-Origin", "tampered");

        CacheResult nextHit = fixture.service.handle(request("/home"));

        assertEquals(
                "original",
                nextHit.response().headers()
                        .firstValue("X-Origin").orElseThrow()
        );
    }

    @Test
    void snapshotsContainStatusTtlAndBodyPreview() throws IOException {
        Fixture fixture = new Fixture(10);
        fixture.originResponse.set(response(201, "x".repeat(200)));

        fixture.service.handle(request("/home"));

        CacheEntrySnapshot snapshot = fixture.service.getEntries().get(0);

        assertEquals(201, snapshot.statusCode());
        assertEquals(30, snapshot.remainingTtlSeconds());
        assertEquals(1, snapshot.lruPosition());
        assertEquals(120, snapshot.bodyPreview().length());
    }

    @Test
    void snapshotsAreImmutable() throws IOException {
        Fixture fixture = new Fixture(10);
        fixture.service.handle(request("/home"));

        List<CacheEntrySnapshot> entries = fixture.service.getEntries();

        assertThrows(
                UnsupportedOperationException.class,
                () -> entries.add(entries.get(0))
        );
    }

    @Test
    void recordsTimelineEventsUsingInjectedClock() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.service.handle(request("/home"));

        assertTrue(fixture.events.stream()
                .anyMatch(event -> event.type().equals("CACHE_MISS")));
        assertTrue(fixture.events.stream()
                .anyMatch(event -> event.type().equals("CACHE_INSERT")));
        assertTrue(fixture.events.stream()
                .anyMatch(event -> event.type().equals("CACHE_HIT")));
        assertTrue(fixture.events.stream()
                .allMatch(event -> event.timestamp().equals(START)));
    }

    @Test
    void recordsModeChangeEvent() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.setMode(SecurityMode.SECURE);

        assertTrue(fixture.events.stream()
                .anyMatch(event -> event.type().equals("MODE_CHANGED")));
    }

    @Test
    void countersAreMutuallyExclusiveForNormalOutcomes() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));    // MISS
        fixture.service.handle(request("/home"));    // HIT
        fixture.service.handle(request("/account")); // BYPASS

        CacheStats stats = fixture.service.getStats();

        assertEquals(3, stats.totalRequests());
        assertEquals(1, stats.cacheMisses());
        assertEquals(1, stats.cacheHits());
        assertEquals(1, stats.cacheBypasses());
    }

    @Test
    void concurrentSameKeyRequestsPerformOnlyOneOriginFetch() throws Exception {
        Fixture fixture = new Fixture(10);
        ExecutorService executor = Executors.newFixedThreadPool(8);

        try {
            List<Callable<CacheResult>> tasks = new ArrayList<>();
            for (int index = 0; index < 24; index++) {
                tasks.add(() -> fixture.service.handle(request("/home")));
            }

            List<Future<CacheResult>> results = executor.invokeAll(tasks);

            for (Future<CacheResult> future : results) {
                assertNotNull(future.get());
            }

            assertEquals(1, fixture.originCalls.get());
            assertEquals(24, fixture.service.getStats().totalRequests());
            assertEquals(1, fixture.service.getStats().cacheMisses());
            assertEquals(23, fixture.service.getStats().cacheHits());
            assertEquals(1, fixture.service.getStats().cacheSize());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void rejectsNullRequest() {
        Fixture fixture = new Fixture(10);

        assertThrows(
                NullPointerException.class,
                () -> fixture.service.handle(null)
        );
    }

    @Test
    void rejectsNullMode() {
        Fixture fixture = new Fixture(10);

        assertThrows(
                NullPointerException.class,
                () -> fixture.service.setMode(null)
        );
    }

    @Test
    void secureModeSeparatesReflectHeaderValues() throws IOException {
        Fixture fixture = new Fixture(10, SecurityMode.SECURE);

        HeaderBag attackerHeaders = new HeaderBag();
        attackerHeaders.add("X-Forwarded-Host", "attacker.lab");

        HeaderBag victimHeaders = new HeaderBag();
        victimHeaders.add("X-Forwarded-Host", "victim.lab");

        RequestData attacker = new RequestData(
                "GET", "/reflect", Map.of(), attackerHeaders, ""
        );
        RequestData victim = new RequestData(
                "GET", "/reflect", Map.of(), victimHeaders, ""
        );

        CacheResult attackerResult = fixture.service.handle(attacker);
        CacheResult victimResult = fixture.service.handle(victim);

        assertEquals(CacheStatus.MISS, attackerResult.status());
        assertEquals(CacheStatus.MISS, victimResult.status());
        assertNotEquals(attackerResult.cacheKey(), victimResult.cacheKey());
        assertEquals(2, fixture.originCalls.get());
    }

    @Test
    void vulnerableModeReusesReflectKeyAcrossHeaderValues() throws IOException {
        Fixture fixture = new Fixture(10, SecurityMode.VULNERABLE);

        HeaderBag attackerHeaders = new HeaderBag();
        attackerHeaders.add("X-Forwarded-Host", "attacker.lab");

        HeaderBag victimHeaders = new HeaderBag();
        victimHeaders.add("X-Forwarded-Host", "victim.lab");

        RequestData attacker = new RequestData(
                "GET", "/reflect", Map.of(), attackerHeaders, ""
        );
        RequestData victim = new RequestData(
                "GET", "/reflect", Map.of(), victimHeaders, ""
        );

        CacheResult attackerResult = fixture.service.handle(attacker);
        CacheResult victimResult = fixture.service.handle(victim);

        assertEquals(CacheStatus.MISS, attackerResult.status());
        assertEquals(CacheStatus.HIT, victimResult.status());
        assertEquals(attackerResult.cacheKey(), victimResult.cacheKey());
        assertEquals(1, fixture.originCalls.get());
    }

    @Test
    void secureModeSeparatesReflectQueryValues() throws IOException {
        Fixture fixture = new Fixture(10, SecurityMode.SECURE);

        RequestData dark = new RequestData(
                "GET", "/reflect-query",
                Map.of("theme", List.of("dark")),
                new HeaderBag(), ""
        );
        RequestData light = new RequestData(
                "GET", "/reflect-query",
                Map.of("theme", List.of("light")),
                new HeaderBag(), ""
        );

        CacheResult darkResult = fixture.service.handle(dark);
        CacheResult lightResult = fixture.service.handle(light);

        assertNotEquals(darkResult.cacheKey(), lightResult.cacheKey());
        assertEquals(2, fixture.originCalls.get());
    }

    @Test
    void vulnerableModeReusesReflectQueryKeyAcrossThemeValues() throws IOException {
        Fixture fixture = new Fixture(10, SecurityMode.VULNERABLE);

        RequestData dark = new RequestData(
                "GET", "/reflect-query",
                Map.of("theme", List.of("dark")),
                new HeaderBag(), ""
        );
        RequestData light = new RequestData(
                "GET", "/reflect-query",
                Map.of("theme", List.of("light")),
                new HeaderBag(), ""
        );

        CacheResult darkResult = fixture.service.handle(dark);
        CacheResult lightResult = fixture.service.handle(light);

        assertEquals(CacheStatus.HIT, lightResult.status());
        assertEquals(darkResult.cacheKey(), lightResult.cacheKey());
        assertEquals(1, fixture.originCalls.get());
    }

    @Test
    void originFailureOnDifferentKeyPreservesExistingValidEntry() throws IOException {
        CacheStore<CacheEntry> store = new CacheStore<>(10);
        AtomicBoolean failReflect = new AtomicBoolean(false);
        AtomicInteger originCalls = new AtomicInteger();

        CacheService service = new CacheService(
                store,
                new CachePolicy(),
                new CacheKeyBuilder(),
                request -> {
                    originCalls.incrementAndGet();
                    if (request.path().equals("/reflect") && failReflect.get()) {
                        throw new IOException("simulated origin failure");
                    }
                    return response(200, "valid-" + request.path());
                },
                Clock.fixed(START, ZoneOffset.UTC)
        );

        service.handle(request("/home"));
        assertEquals(1, store.size());
        assertTrue(service.getEntries().stream()
                .anyMatch(entry -> entry.path().equals("/home")));

        failReflect.set(true);
        assertThrows(IOException.class, () -> service.handle(request("/reflect")));

        assertEquals(2, originCalls.get());
        assertEquals(1, store.size());
        assertTrue(service.getEntries().stream()
                .anyMatch(entry -> entry.path().equals("/home")));
        assertFalse(service.getEntries().stream()
                .anyMatch(entry -> entry.path().equals("/reflect")));
        assertEquals(2, service.getStats().totalRequests());
        assertEquals(2, service.getStats().cacheMisses());
        assertEquals(0, service.getStats().cacheHits());
        assertEquals(0, service.getStats().cacheBypasses());
        assertEquals(
                service.getStats().totalRequests(),
                service.getStats().cacheHits()
                        + service.getStats().cacheMisses()
                        + service.getStats().cacheBypasses()
        );
    }

    @Test
    void clearAfterCompletedRequestsRemovesAllStoreAndLruReferences() throws IOException {
        Fixture fixture = new Fixture(10);

        fixture.service.handle(request("/home"));
        fixture.service.handle(request("/reflect"));
        fixture.service.handle(request("/home"));

        assertFalse(fixture.store.isEmpty());
        assertFalse(fixture.store.snapshotEntries().isEmpty());

        fixture.service.clear();

        assertTrue(fixture.store.isEmpty());
        assertEquals(0, fixture.store.size());
        assertTrue(fixture.store.snapshotEntries().isEmpty());
        assertTrue(fixture.store.mostRecentlyUsedKey().isEmpty());
        assertTrue(fixture.store.leastRecentlyUsedKey().isEmpty());
        assertTrue(fixture.service.getEntries().isEmpty());
        assertEquals(0, fixture.service.getStats().cacheSize());

        // Clear must not reset cumulative request outcomes.
        assertEquals(3, fixture.service.getStats().totalRequests());
        assertEquals(2, fixture.service.getStats().cacheMisses());
        assertEquals(1, fixture.service.getStats().cacheHits());
    }

    @Test
    void requestOutcomeCountersRemainConsistentWhenOriginFails() throws IOException {
        AtomicBoolean failNextOrigin = new AtomicBoolean(false);
        CacheService service = new CacheService(
                new CacheStore<>(10),
                new CachePolicy(),
                new CacheKeyBuilder(),
                request -> {
                    if (failNextOrigin.get()) {
                        throw new IOException("simulated origin failure");
                    }
                    return response(200, "ok");
                },
                Clock.fixed(START, ZoneOffset.UTC)
        );

        service.handle(request("/home"));       // MISS
        service.handle(request("/home"));       // HIT
        service.handle(request("/account"));    // BYPASS

        failNextOrigin.set(true);
        assertThrows(IOException.class, () -> service.handle(request("/reflect"))); // failed MISS

        CacheStats stats = service.getStats();
        assertEquals(4, stats.totalRequests());
        assertEquals(1, stats.cacheHits());
        assertEquals(2, stats.cacheMisses());
        assertEquals(1, stats.cacheBypasses());
        assertEquals(
                stats.totalRequests(),
                stats.cacheHits() + stats.cacheMisses() + stats.cacheBypasses()
        );
    }


    @Test
    void vulnerableToSecureSwitchDoesNotReuseOldPoisonedEntry() throws IOException {
        Fixture fixture = new Fixture(10, SecurityMode.VULNERABLE);

        HeaderBag attackerHeaders = new HeaderBag();
        attackerHeaders.add("X-Forwarded-Host", "attacker.lab");
        RequestData attacker = new RequestData(
                "GET", "/reflect", Map.of(), attackerHeaders, ""
        );

        HeaderBag victimHeaders = new HeaderBag();
        victimHeaders.add("X-Forwarded-Host", "victim.lab");
        RequestData victim = new RequestData(
                "GET", "/reflect", Map.of(), victimHeaders, ""
        );

        CacheResult vulnerableResult = fixture.service.handle(attacker);
        assertEquals(CacheStatus.MISS, vulnerableResult.status());
        assertEquals(1, fixture.service.getStats().cacheSize());

        fixture.service.setMode(SecurityMode.SECURE);

        assertEquals(0, fixture.service.getStats().cacheSize());
        CacheResult secureResult = fixture.service.handle(victim);

        assertEquals(CacheStatus.MISS, secureResult.status());
        assertNotEquals(vulnerableResult.cacheKey(), secureResult.cacheKey());
        assertEquals(2, fixture.originCalls.get());
        assertEquals(2, fixture.service.getStats().totalRequests());
        assertEquals(2, fixture.service.getStats().cacheMisses());
        assertEquals(0, fixture.service.getStats().cacheHits());
    }

    @Test
    void secureToVulnerableSwitchDoesNotReuseOldSecureEntry() throws IOException {
        Fixture fixture = new Fixture(10, SecurityMode.SECURE);

        HeaderBag attackerHeaders = new HeaderBag();
        attackerHeaders.add("X-Forwarded-Host", "attacker.lab");
        RequestData attacker = new RequestData(
                "GET", "/reflect", Map.of(), attackerHeaders, ""
        );

        HeaderBag victimHeaders = new HeaderBag();
        victimHeaders.add("X-Forwarded-Host", "victim.lab");
        RequestData victim = new RequestData(
                "GET", "/reflect", Map.of(), victimHeaders, ""
        );

        CacheResult secureResult = fixture.service.handle(attacker);
        assertEquals(CacheStatus.MISS, secureResult.status());
        assertEquals(1, fixture.service.getStats().cacheSize());

        fixture.service.setMode(SecurityMode.VULNERABLE);

        assertEquals(0, fixture.service.getStats().cacheSize());
        CacheResult vulnerableMiss = fixture.service.handle(victim);
        CacheResult vulnerableHit = fixture.service.handle(victim);

        assertEquals(CacheStatus.MISS, vulnerableMiss.status());
        assertEquals(CacheStatus.HIT, vulnerableHit.status());
        assertEquals(vulnerableMiss.cacheKey(), vulnerableHit.cacheKey());
        assertEquals(2, fixture.originCalls.get());
        assertEquals(3, fixture.service.getStats().totalRequests());
        assertEquals(2, fixture.service.getStats().cacheMisses());
        assertEquals(1, fixture.service.getStats().cacheHits());
    }

    @Test
    void concurrentMixedOutcomesKeepStatisticsConsistent() throws Exception {
        Fixture fixture = new Fixture(10);
        int workers = 8;
        int cacheableRequests = 10;
        int bypassRequests = 10;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(workers);

        try {
            List<Callable<CacheResult>> tasks = new ArrayList<>();

            for (int index = 0; index < cacheableRequests; index++) {
                tasks.add(() -> {
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Start gate timed out");
                    }
                    return fixture.service.handle(request("/home"));
                });
            }

            for (int index = 0; index < bypassRequests; index++) {
                tasks.add(() -> {
                    if (!start.await(5, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Start gate timed out");
                    }
                    return fixture.service.handle(request("/account"));
                });
            }

            List<Future<CacheResult>> futures = new ArrayList<>();
            for (Callable<CacheResult> task : tasks) {
                futures.add(executor.submit(task));
            }

            start.countDown();

            int hits = 0;
            int misses = 0;
            int bypasses = 0;

            for (Future<CacheResult> future : futures) {
                CacheResult result = future.get(10, TimeUnit.SECONDS);
                assertNotNull(result);

                switch (result.status()) {
                    case HIT -> hits++;
                    case MISS -> misses++;
                    case BYPASS -> bypasses++;
                }
            }

            CacheStats stats = fixture.service.getStats();
            int actualRequests = cacheableRequests + bypassRequests;

            assertEquals(actualRequests, stats.totalRequests());
            assertEquals(hits, stats.cacheHits());
            assertEquals(misses, stats.cacheMisses());
            assertEquals(bypasses, stats.cacheBypasses());
            assertEquals(
                    stats.totalRequests(),
                    stats.cacheHits() + stats.cacheMisses() + stats.cacheBypasses()
            );
            assertEquals(cacheableRequests - 1, stats.cacheHits());
            assertEquals(1, stats.cacheMisses());
            assertEquals(bypassRequests, stats.cacheBypasses());
            assertEquals(1, fixture.originCalls.get() - bypassRequests);
            assertEquals(1, stats.cacheSize());
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}