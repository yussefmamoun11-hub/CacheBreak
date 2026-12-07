package com.cachebreak.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

class ProxyServerTest {

    private OriginServer origin;
    private ProxyServer proxy;
    private HttpClient client;

    @BeforeEach
    void setUp() throws IOException {
        origin = new OriginServer(0);
        origin.start();

        proxy = new ProxyServer(0, origin.getPort());
        proxy.start();

        client = HttpClient.newHttpClient();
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

    private HttpResponse<String> get(String path)
            throws IOException, InterruptedException {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + proxy.getPort() + path))
                .GET()
                .build();

        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void startsOnAnAvailableDynamicPort() {
        assertTrue(proxy.isRunning());
        assertTrue(proxy.getPort() > 0);
        assertNotEquals(8080, proxy.getPort());
    }

    @Test
    void forwardsHomeRequestToOrigin() throws Exception {
        HttpResponse<String> response = get("/home");

        assertEquals(200, response.statusCode());
        assertEquals("CacheBreak Origin Home", response.body());
    }

    @Test
    void forwardsQueryParametersToOrigin() throws Exception {
        HttpResponse<String> response = get("/reflect-query?theme=dark");

        assertEquals(200, response.statusCode());
        assertEquals("theme: dark", response.body());
    }

    @Test
    void forwardsCustomRequestHeadersToOrigin() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://127.0.0.1:" + proxy.getPort() + "/reflect"
                ))
                .header("X-Forwarded-Host", "attacker.example")
                .GET()
                .build();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(200, response.statusCode());
        assertEquals(
                "X-Forwarded-Host: attacker.example",
                response.body()
        );
    }

    @Test
    void forwardsUnknownEndpointResponse() throws Exception {
        HttpResponse<String> response = get("/unknown-endpoint");

        assertEquals(404, response.statusCode());
        assertEquals("Not Found", response.body());
    }

    @Test
    void forwardsMethodNotAllowedResponse() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://127.0.0.1:" + proxy.getPort() + "/home"
                ))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(405, response.statusCode());
        assertEquals("Method Not Allowed", response.body());
    }

    @Test
    void responseContainsSecurityHeader() throws Exception {
        HttpResponse<String> response = get("/home");

        assertEquals(
                "nosniff",
                response.headers()
                        .firstValue("X-Content-Type-Options")
                        .orElse("")
        );
    }

    @Test
    void returnsBadGatewayWhenOriginIsUnavailable() throws Exception {
        try (ProxyServer unavailableProxy = new ProxyServer(0, 0)) {
            unavailableProxy.start();

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(
                            "http://127.0.0.1:"
                                    + unavailableProxy.getPort()
                                    + "/home"
                    ))
                    .GET()
                    .build();

            HttpResponse<String> response = client.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            assertEquals(502, response.statusCode());
            assertEquals("Bad Gateway", response.body());
        }
    }

    @Test
    void startingAlreadyRunningServerThrowsException() {
        assertThrows(IllegalStateException.class, proxy::start);
    }

    @Test
    void stopIsSafeToCallMoreThanOnce() {
        proxy.stop();
        proxy.stop();

        assertFalse(proxy.isRunning());
        assertEquals(-1, proxy.getPort());
    }

    @Test
    void rejectsInvalidPorts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ProxyServer(-1, 8081)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new ProxyServer(8080, 65536)
        );
    }
}