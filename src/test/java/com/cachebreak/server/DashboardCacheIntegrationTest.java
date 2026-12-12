package com.cachebreak.server;

import com.cachebreak.cache.CacheEntry;
import com.cachebreak.cache.CacheKeyBuilder;
import com.cachebreak.cache.CachePolicy;
import com.cachebreak.cache.CacheService;
import com.cachebreak.cache.CacheStore;
import com.cachebreak.cache.SecurityMode;
import com.cachebreak.logging.TimelineLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.*;

class DashboardCacheIntegrationTest {

    private OriginServer origin;
    private ProxyServer proxy;
    private DashboardServer dashboard;
    private CacheService cacheService;
    private HttpClient client;

    @BeforeEach
    void setUp() throws Exception {
        origin = new OriginServer(0);
        origin.start();
        TimelineLogger timeline = new TimelineLogger();
        cacheService = new CacheService(
                new CacheStore<CacheEntry>(10),
                new CachePolicy(),
                new CacheKeyBuilder(),
                new OriginHttpFetcher(origin.getPort()),
                Clock.systemUTC(),
                SecurityMode.VULNERABLE,
                timeline::add
        );
        proxy = new ProxyServer(0, origin.getPort(), cacheService);
        proxy.start();
        dashboard = new DashboardServer(0, cacheService, timeline, origin, proxy);
        dashboard.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() {
        if (dashboard != null) dashboard.close();
        if (proxy != null) proxy.close();
        if (origin != null) origin.close();
    }

    private HttpResponse<String> dashboardRequest(String path, String method, String body)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + dashboard.getPort() + path));
        if ("POST".equals(method)) {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        } else {
            builder.GET();
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void requestProxyHome() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + proxy.getPort() + "/home"))
                .GET().build();
        client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void dashboardStatisticsComeFromLiveCacheService() throws Exception {
        requestProxyHome();
        HttpResponse<String> response = dashboardRequest("/api/dashboard", "GET", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"success\":true"));
        assertTrue(response.body().contains("\"totalRequests\":1"));
        assertTrue(response.body().contains("\"cacheMisses\":1"));
        assertTrue(response.body().contains("\"cacheSize\":1"));
    }

    @Test
    void cacheInspectorMapsJavaStatusCodeToContractStatus() throws Exception {
        requestProxyHome();
        HttpResponse<String> response = dashboardRequest("/api/cache", "GET", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"path\":\"/home\""));
        assertTrue(response.body().contains("\"status\":200"));
        assertTrue(response.body().contains("\"remainingTtlSeconds\""));
        assertTrue(response.body().contains("\"lruPosition\":1"));
        assertTrue(response.body().contains("\"bodyPreview\""));
        assertFalse(response.body().contains("\"statusCode\""));
    }

    @Test
    void clearEndpointClearsTheActualCache() throws Exception {
        requestProxyHome();
        HttpResponse<String> clear = dashboardRequest("/api/cache/clear", "POST", "");

        assertEquals(200, clear.statusCode());
        assertTrue(clear.body().contains("\"cleared\":true"));
        assertEquals(0, cacheService.getStats().cacheSize());
        assertTrue(cacheService.getEntries().isEmpty());
    }

    @Test
    void modeEndpointChangesModeAndClearsCache() throws Exception {
        requestProxyHome();
        HttpResponse<String> changed = dashboardRequest(
                "/api/mode", "POST", "{\"mode\":\"SECURE\"}"
        );

        assertEquals(200, changed.statusCode());
        assertTrue(changed.body().contains("\"cacheCleared\":true"));
        assertEquals(SecurityMode.SECURE, cacheService.getMode());
        assertEquals(0, cacheService.getStats().cacheSize());

        HttpResponse<String> current = dashboardRequest("/api/mode", "GET", null);
        assertTrue(current.body().contains("\"mode\":\"SECURE\""));
    }

    @Test
    void timelineEndpointReturnsCacheEvents() throws Exception {
        requestProxyHome();
        HttpResponse<String> response = dashboardRequest("/api/timeline", "GET", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("CACHE_MISS"));
        assertTrue(response.body().contains("ORIGIN_REQUEST"));
        assertTrue(response.body().contains("ORIGIN_RESPONSE"));
        assertTrue(response.body().contains("CACHE_INSERT"));
    }

    @Test
    void modeEndpointDoesNotReportCacheClearWhenModeIsUnchanged() throws Exception {
        requestProxyHome();
        HttpResponse<String> changed = dashboardRequest(
                "/api/mode", "POST", "{\"mode\":\"VULNERABLE\"}"
        );

        assertEquals(200, changed.statusCode());
        assertTrue(changed.body().contains("\"cacheCleared\":false"));
        assertEquals(1, cacheService.getStats().cacheSize());
    }

    @Test
    void modeEndpointRejectsMalformedJsonAndUnknownModes() throws Exception {
        HttpResponse<String> malformed = dashboardRequest("/api/mode", "POST", "{bad");
        HttpResponse<String> unknown = dashboardRequest(
                "/api/mode", "POST", "{\"mode\":\"UNKNOWN\"}"
        );

        assertEquals(400, malformed.statusCode());
        assertTrue(malformed.body().contains("\"success\":false"));
        assertEquals(400, unknown.statusCode());
        assertTrue(unknown.body().contains("\"success\":false"));
    }

    @Test
    void dashboardRejectsWrongMethodsAndUnknownEndpointsWithErrorEnvelope() throws Exception {
        HttpResponse<String> wrongMethod = dashboardRequest("/api/dashboard", "POST", "{}");
        HttpResponse<String> unknown = dashboardRequest("/api/not-real", "GET", null);

        assertEquals(405, wrongMethod.statusCode());
        assertTrue(wrongMethod.body().contains("\"success\":false"));
        assertEquals(404, unknown.statusCode());
        assertTrue(unknown.body().contains("\"success\":false"));
    }

    @Test
    void healthEndpointChecksAllRunningComponents() throws Exception {
        HttpResponse<String> response = dashboardRequest("/api/health", "GET", null);

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"dashboard\":\"UP\""));
        assertTrue(response.body().contains("\"origin\":\"UP\""));
        assertTrue(response.body().contains("\"proxy\":\"UP\""));
    }

    @Test
    void headerAttackEndpointReturnsLiveVulnerableResult() throws Exception {
        HttpResponse<String> response = dashboardRequest(
                "/api/attack/header",
                "POST",
                "{\"attackerValue\":\"attacker.example\"}"
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"success\":true"));
        assertTrue(response.body().contains("\"attackType\":\"HEADER\""));
        assertTrue(response.body().contains("\"mode\":\"VULNERABLE\""));
        assertTrue(response.body().contains("\"attackerCacheStatus\":\"MISS\""));
        assertTrue(response.body().contains("\"victimCacheStatus\":\"HIT\""));
        assertTrue(response.body().contains("\"attackSuccessful\":true"));
        assertTrue(response.body().contains("attacker.example"));
    }

    @Test
    void queryAttackEndpointReturnsLiveVulnerableResult() throws Exception {
        HttpResponse<String> response = dashboardRequest(
                "/api/attack/query",
                "POST",
                "{\"attackerValue\":\"attacker-theme\"}"
        );

        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"success\":true"));
        assertTrue(response.body().contains("\"attackType\":\"QUERY\""));
        assertTrue(response.body().contains("\"mode\":\"VULNERABLE\""));
        assertTrue(response.body().contains("\"attackerCacheStatus\":\"MISS\""));
        assertTrue(response.body().contains("\"victimCacheStatus\":\"HIT\""));
        assertTrue(response.body().contains("\"attackSuccessful\":true"));
        assertTrue(response.body().contains("attacker-theme"));
    }

    @Test
    void attackEndpointsReturnSecureResultsWhenSecureModeIsEnabled() throws Exception {
        cacheService.setMode(SecurityMode.SECURE);

        HttpResponse<String> headerResponse = dashboardRequest(
                "/api/attack/header",
                "POST",
                "{\"attackerValue\":\"attacker.example\"}"
        );

        assertEquals(200, headerResponse.statusCode());
        assertTrue(headerResponse.body().contains("\"mode\":\"SECURE\""));
        assertTrue(headerResponse.body().contains("\"attackerCacheStatus\":\"MISS\""));
        assertTrue(headerResponse.body().contains("\"victimCacheStatus\":\"MISS\""));
        assertTrue(headerResponse.body().contains("\"attackSuccessful\":false"));

        HttpResponse<String> queryResponse = dashboardRequest(
                "/api/attack/query",
                "POST",
                "{\"attackerValue\":\"attacker-theme\"}"
        );

        assertEquals(200, queryResponse.statusCode());
        assertTrue(queryResponse.body().contains("\"mode\":\"SECURE\""));
        assertTrue(queryResponse.body().contains("\"attackerCacheStatus\":\"MISS\""));
        assertTrue(queryResponse.body().contains("\"victimCacheStatus\":\"MISS\""));
        assertTrue(queryResponse.body().contains("\"attackSuccessful\":false"));
    }

    @Test
    void attackEndpointsRejectInvalidRequestBodies() throws Exception {
        HttpResponse<String> malformed = dashboardRequest(
                "/api/attack/header", "POST", "{bad"
        );

        HttpResponse<String> blankValue = dashboardRequest(
                "/api/attack/query", "POST", "{\"attackerValue\":\" \"}"
        );

        assertEquals(400, malformed.statusCode());
        assertTrue(malformed.body().contains("\"success\":false"));

        assertEquals(400, blankValue.statusCode());
        assertTrue(blankValue.body().contains("\"success\":false"));
    }

    @Test
    void attackEndpointsRejectEmptyAndMissingAttackerValues() throws Exception {
        HttpResponse<String> empty = dashboardRequest(
                "/api/attack/header", "POST", ""
        );
        HttpResponse<String> missing = dashboardRequest(
                "/api/attack/query", "POST", "{}"
        );

        assertEquals(400, empty.statusCode());
        assertTrue(empty.body().contains("\\"success\\":false"));
        assertEquals(400, missing.statusCode());
        assertTrue(missing.body().contains("\\"success\\":false"));
    }

    @Test
    void attackEndpointReturnsInternalErrorWhenOriginIsUnavailable() throws Exception {
        origin.close();

        HttpResponse<String> response = dashboardRequest(
                "/api/attack/header",
                "POST",
                "{\\"attackerValue\\":\\"attacker.example\\"}"
        );

        assertEquals(500, response.statusCode());
        assertTrue(response.body().contains("\\"success\\":false"));
        assertTrue(response.body().contains("Attack simulation failed"));
    }

    @Test
    void attackEndpointReturnsInternalErrorWhenProxyIsUnavailable() throws Exception {
        proxy.close();

        HttpResponse<String> response = dashboardRequest(
                "/api/attack/query",
                "POST",
                "{\\"attackerValue\\":\\"attacker-theme\\"}"
        );

        assertEquals(500, response.statusCode());
        assertTrue(response.body().contains("\\"success\\":false"));
        assertTrue(response.body().contains("Attack simulation failed"));
    }

    @Test
    void attackEndpointsRejectWrongHttpMethod() throws Exception {
        HttpResponse<String> response = dashboardRequest(
                "/api/attack/header", "GET", null
        );

        assertEquals(405, response.statusCode());
        assertTrue(response.body().contains("\"success\":false"));
    }
}