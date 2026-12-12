package com.cachebreak.attack;

import com.cachebreak.cache.CacheEntry;
import com.cachebreak.cache.CacheKeyBuilder;
import com.cachebreak.cache.CachePolicy;
import com.cachebreak.cache.CacheService;
import com.cachebreak.cache.CacheStore;
import com.cachebreak.cache.SecurityMode;
import com.cachebreak.logging.TimelineLogger;
import com.cachebreak.server.OriginHttpFetcher;
import com.cachebreak.server.OriginServer;
import com.cachebreak.server.ProxyServer;
import com.cachebreak.model.TimelineEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AttackSimulatorTest {

    private OriginServer origin;
    private ProxyServer proxy;
    private CacheService cacheService;
    private TimelineLogger timeline;
    private AttackSimulator simulator;

    @BeforeEach
    void setUp() throws Exception {
        origin = new OriginServer(0);
        origin.start();

        timeline = new TimelineLogger();

        cacheService = new CacheService(
                new CacheStore<CacheEntry>(10),
                new CachePolicy(),
                new CacheKeyBuilder(),
                new OriginHttpFetcher(origin.getPort()),
                Clock.systemUTC(),
                SecurityMode.VULNERABLE,
                timeline::add
        );

        proxy = new ProxyServer(
                0,
                origin.getPort(),
                cacheService,
                timeline::add
        );
        proxy.start();

        simulator = new AttackSimulator(
                proxy.getPort(),
                cacheService,
                timeline
        );
    }

    @AfterEach
    void tearDown() {
        if (proxy != null) {
            proxy.close();
        }

        if (origin != null) {
            origin.close();
        }
    }

    @Test
    void headerAttackShouldSucceedInVulnerableMode() throws Exception {
        cacheService.setMode(SecurityMode.VULNERABLE);

        AttackSimulator.AttackResult result =
                simulator.runHeaderAttack("attacker.example");

        assertEquals("HEADER", result.attackType());
        assertEquals("VULNERABLE", result.mode());
        assertEquals(200, result.attackerHttpStatus());
        assertEquals(200, result.victimHttpStatus());

        assertEquals("MISS", result.attackerCacheStatus());
        assertEquals("HIT", result.victimCacheStatus());

        assertNotNull(result.attackerCacheKey());
        assertEquals(result.attackerCacheKey(), result.victimCacheKey());

        assertTrue(result.victimResponse().contains("attacker.example"));
        assertTrue(result.attackSuccessful());
    }

    @Test
    void headerAttackShouldFailInSecureMode() throws Exception {
        cacheService.setMode(SecurityMode.SECURE);

        AttackSimulator.AttackResult result =
                simulator.runHeaderAttack("attacker.example");

        assertEquals("SECURE", result.mode());
        assertEquals("MISS", result.attackerCacheStatus());
        assertEquals("MISS", result.victimCacheStatus());

        assertNotNull(result.attackerCacheKey());
        assertNotNull(result.victimCacheKey());
        assertNotEquals(result.attackerCacheKey(), result.victimCacheKey());

        assertFalse(result.victimResponse().contains("attacker.example"));
        assertFalse(result.attackSuccessful());
    }

    @Test
    void queryAttackShouldSucceedInVulnerableMode() throws Exception {
        cacheService.setMode(SecurityMode.VULNERABLE);

        AttackSimulator.AttackResult result =
                simulator.runQueryAttack("attacker-theme");

        assertEquals("QUERY", result.attackType());
        assertEquals("VULNERABLE", result.mode());
        assertEquals("MISS", result.attackerCacheStatus());
        assertEquals("HIT", result.victimCacheStatus());

        assertNotNull(result.attackerCacheKey());
        assertEquals(result.attackerCacheKey(), result.victimCacheKey());

        assertTrue(result.victimResponse().contains("attacker-theme"));
        assertTrue(result.attackSuccessful());
    }

    @Test
    void queryAttackShouldFailInSecureMode() throws Exception {
        cacheService.setMode(SecurityMode.SECURE);

        AttackSimulator.AttackResult result =
                simulator.runQueryAttack("attacker-theme");

        assertEquals("SECURE", result.mode());
        assertEquals("MISS", result.attackerCacheStatus());
        assertEquals("MISS", result.victimCacheStatus());

        assertNotNull(result.attackerCacheKey());
        assertNotNull(result.victimCacheKey());
        assertNotEquals(result.attackerCacheKey(), result.victimCacheKey());

        assertFalse(result.victimResponse().contains("attacker-theme"));
        assertFalse(result.attackSuccessful());
    }

    @Test
    void secureModeReportsDistinctKeysForAttackerAndVictimRequests() throws Exception {
        cacheService.setMode(SecurityMode.SECURE);

        AttackSimulator.AttackResult result =
                simulator.runHeaderAttack("attacker.example");

        assertNotNull(result.attackerCacheKey());
        assertNotNull(result.victimCacheKey());
        assertNotEquals(result.attackerCacheKey(), result.victimCacheKey());
        // Cache keys are SHA-256 digests; assert their relationship, not plaintext contents.
    }

    @Test
    void vulnerableModeReportsTheSameKeyForAttackerAndVictimRequests() throws Exception {
        cacheService.setMode(SecurityMode.VULNERABLE);

        AttackSimulator.AttackResult result =
                simulator.runHeaderAttack("attacker.example");

        assertNotNull(result.attackerCacheKey());
        assertEquals(result.attackerCacheKey(), result.victimCacheKey());
    }

    @Test
    void repeatedAttacksUseOnlyTheirOwnTimelineCacheEvents() throws Exception {
        cacheService.setMode(SecurityMode.SECURE);

        AttackSimulator.AttackResult first =
                simulator.runHeaderAttack("first-attacker.example");
        AttackSimulator.AttackResult second =
                simulator.runHeaderAttack("second-attacker.example");

        // Secure mode varies the attacker key, while the victim request is identical.
        assertNotNull(first.attackerCacheKey());
        assertNotNull(first.victimCacheKey());
        assertNotNull(second.attackerCacheKey());
        assertNotNull(second.victimCacheKey());
        assertNotEquals(first.attackerCacheKey(), first.victimCacheKey());
        assertNotEquals(second.attackerCacheKey(), second.victimCacheKey());
        assertNotEquals(first.attackerCacheKey(), second.attackerCacheKey());
        assertEquals(first.victimCacheKey(), second.victimCacheKey());
    }

    @Test
    void originFailureIsReportedAndLoggedAsAnError() throws Exception {
        origin.close();

        assertThrows(
                java.io.IOException.class,
                () -> simulator.runHeaderAttack("attacker.example")
        );

        assertTrue(timeline.getEvents().stream()
                .anyMatch(event -> "ERROR".equals(event.type())));
    }

    @Test
    void proxyFailureIsReportedAndLoggedAsAnError() throws Exception {
        proxy.close();

        assertThrows(
                java.io.IOException.class,
                () -> simulator.runQueryAttack("attacker-theme")
        );

        assertTrue(timeline.getEvents().stream()
                .anyMatch(event -> "ERROR".equals(event.type())));
    }

    @Test
    void simulatorShouldRejectBlankAttackerValue() {
        assertThrows(
                IllegalArgumentException.class,
                () -> simulator.runHeaderAttack(" ")
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> simulator.runQueryAttack("")
        );
    }

    @Test
    void simulatorShouldRecordItsTimelineEvents() throws Exception {
        simulator.runHeaderAttack("attacker.example");

        List<String> types = timeline.getEvents()
                .stream()
                .map(TimelineEvent::type)
                .toList();

        assertTrue(types.contains("ATTACK_STARTED"));
        assertTrue(types.contains("VICTIM_REQUEST"));
        assertTrue(types.contains("ATTACK_COMPLETED"));
    }
}
