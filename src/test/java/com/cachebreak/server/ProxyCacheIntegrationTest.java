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

class ProxyCacheIntegrationTest {

    private OriginServer origin;
    private ProxyServer proxy;
    private CacheService cacheService;
    private TimelineLogger timeline;
    private HttpClient client;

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
        proxy = new ProxyServer(0, origin.getPort(), cacheService, timeline::add);
        proxy.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() {
        if (proxy != null) proxy.close();
        if (origin != null) origin.close();
    }

    private HttpResponse<String> get(String path, String headerName, String headerValue)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + proxy.getPort() + path))
                .GET();
        if (headerName != null) builder.header(headerName, headerValue);
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void proxyUsesCacheServiceForMissThenHit() throws Exception {
        HttpResponse<String> first = get("/home", null, null);
        HttpResponse<String> second = get("/home", null, null);

        assertEquals(200, first.statusCode());
        assertEquals(200, second.statusCode());
        assertEquals("MISS", first.headers().firstValue("X-Cache-Status").orElseThrow());
        assertEquals("HIT", second.headers().firstValue("X-Cache-Status").orElseThrow());
        assertEquals(1, cacheService.getStats().cacheMisses());
        assertEquals(1, cacheService.getStats().cacheHits());
        assertEquals(1, cacheService.getStats().cacheSize());
    }

    @Test
    void accountAlwaysBypassesCache() throws Exception {
        HttpResponse<String> first = get("/account", null, null);
        HttpResponse<String> second = get("/account", null, null);

        assertEquals(200, first.statusCode());
        assertEquals("BYPASS", first.headers().firstValue("X-Cache-Status").orElseThrow());
        assertEquals("BYPASS", second.headers().firstValue("X-Cache-Status").orElseThrow());
        assertEquals(2, cacheService.getStats().cacheBypasses());
        assertEquals(0, cacheService.getStats().cacheSize());
    }

    @Test
    void vulnerableHeaderModeReusesTheSameCacheEntry() throws Exception {
        HttpResponse<String> attacker = get("/reflect", "X-Forwarded-Host", "attacker.lab");
        HttpResponse<String> victim = get("/reflect", "X-Forwarded-Host", "victim.lab");

        assertEquals("X-Forwarded-Host: attacker.lab", attacker.body());
        assertEquals("X-Forwarded-Host: attacker.lab", victim.body());
        assertEquals("HIT", victim.headers().firstValue("X-Cache-Status").orElseThrow());
    }

    @Test
    void secureHeaderModeSeparatesDifferentHeaderValues() throws Exception {
        cacheService.setMode(SecurityMode.SECURE);
        HttpResponse<String> attacker = get("/reflect", "X-Forwarded-Host", "attacker.lab");
        HttpResponse<String> victim = get("/reflect", "X-Forwarded-Host", "victim.lab");

        assertEquals("X-Forwarded-Host: attacker.lab", attacker.body());
        assertEquals("X-Forwarded-Host: victim.lab", victim.body());
        assertEquals("MISS", victim.headers().firstValue("X-Cache-Status").orElseThrow());
    }

    @Test
    void secureQueryModeSeparatesThemeValues() throws Exception {
        cacheService.setMode(SecurityMode.SECURE);
        HttpResponse<String> dark = get("/reflect-query?theme=dark", null, null);
        HttpResponse<String> light = get("/reflect-query?theme=light", null, null);

        assertEquals("theme: dark", dark.body());
        assertEquals("theme: light", light.body());
        assertEquals("MISS", light.headers().firstValue("X-Cache-Status").orElseThrow());
    }

    @Test
    void proxyRecordsRequestReceivedBeforeCacheOutcome() throws Exception {
        get("/home", null, null);

        assertEquals("REQUEST_RECEIVED", timeline.getEvents().get(0).type());
        assertEquals("CACHE_MISS", timeline.getEvents().get(1).type());
    }

    @Test
    void connectionNominatedRequestHeaderIsNotForwardedToOrigin() throws Exception {
        try (java.net.Socket socket = new java.net.Socket("127.0.0.1", proxy.getPort())) {
            socket.setSoTimeout(5000);
            String request = "GET /reflect HTTP/1.1\r\n"
                    + "Host: 127.0.0.1\r\n"
                    + "Connection: X-Forwarded-Host, close\r\n"
                    + "X-Forwarded-Host: attacker.lab\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            socket.getOutputStream().flush();
            java.io.ByteArrayOutputStream responseBytes = new java.io.ByteArrayOutputStream();
            java.io.InputStream responseStream = socket.getInputStream();
            String response;
            while (true) {
                int nextByte = responseStream.read();
                if (nextByte < 0) {
                    break;
                }
                responseBytes.write(nextByte);
                response = responseBytes.toString(java.nio.charset.StandardCharsets.UTF_8);
                // The proxy may keep the HTTP/1.1 connection alive. Stop once
                // the complete expected response body marker has arrived;
                // waiting for EOF would incorrectly time out on keep-alive.
                if (response.contains("X-Forwarded-Host: <missing>")) {
                    break;
                }
            }
            response = responseBytes.toString(java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(response.startsWith("HTTP/1.1 200") || response.startsWith("HTTP/1.0 200"), response);
            assertTrue(response.contains("X-Forwarded-Host: <missing>"), response);
        }
    }

    @Test
    void postRequestIsForwardedAsBypass() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + proxy.getPort() + "/home"))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(405, response.statusCode());
        assertEquals("BYPASS", response.headers().firstValue("X-Cache-Status").orElseThrow());
    }
}