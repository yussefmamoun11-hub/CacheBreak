package com.cachebreak.server;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.Socket;

import static org.junit.jupiter.api.Assertions.*;

class OriginServerTest {

    private OriginServer server;
    private HttpClient client;

    @BeforeEach
    void setUp() throws IOException {
        server = new OriginServer(0);
        server.start();
        client = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() {
        server.close();
    }

    private HttpResponse<String> get(String path)
            throws IOException, InterruptedException {

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + server.getPort() + path))
                .GET()
                .build();

        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void startsOnAnAvailableDynamicPort() {
        assertTrue(server.isRunning());
        assertTrue(server.getPort() > 0);
        assertTrue(server.getPort() <= 65535);
    }

    @Test
    void healthEndpointReturnsOk() throws Exception {
        HttpResponse<String> response = get("/health");

        assertEquals(200, response.statusCode());
        assertEquals("OK", response.body());
    }

    @Test
    void homeEndpointReturnsExpectedContent() throws Exception {
        HttpResponse<String> response = get("/home");

        assertEquals(200, response.statusCode());
        assertEquals("CacheBreak Origin Home", response.body());
    }

    @Test
    void reflectEndpointReturnsForwardedHost() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://127.0.0.1:" + server.getPort() + "/reflect"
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
    void reflectEndpointHandlesMissingForwardedHost() throws Exception {
        HttpResponse<String> response = get("/reflect");

        assertEquals(200, response.statusCode());
        assertEquals("X-Forwarded-Host: <missing>", response.body());
    }

    @Test
    void reflectQueryEndpointReturnsTheme() throws Exception {
        HttpResponse<String> response = get("/reflect-query?theme=dark");

        assertEquals(200, response.statusCode());
        assertEquals("theme: dark", response.body());
    }

    @Test
    void reflectQueryEndpointDecodesUrlEncodedTheme() throws Exception {
        HttpResponse<String> response =
                get("/reflect-query?theme=dark%20mode");

        assertEquals(200, response.statusCode());
        assertEquals("theme: dark mode", response.body());
    }

    @Test
    void reflectQueryEndpointUsesFirstRepeatedThemeValue()
            throws Exception {

        HttpResponse<String> response =
                get("/reflect-query?theme=dark&theme=light");

        assertEquals(200, response.statusCode());
        assertEquals("theme: dark", response.body());
    }

    @Test
    void reflectQueryEndpointUsesDefaultWhenThemeIsMissing()
            throws Exception {

        HttpResponse<String> response = get("/reflect-query");

        assertEquals(200, response.statusCode());
        assertEquals("theme: default", response.body());
    }

    @Test
    void unknownEndpointReturnsNotFound() throws Exception {
        HttpResponse<String> response = get("/unknown");

        assertEquals(404, response.statusCode());
        assertEquals("Not Found", response.body());
    }

    @Test
    void nonGetMethodReturnsMethodNotAllowed() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(
                        "http://127.0.0.1:" + server.getPort() + "/health"
                ))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(405, response.statusCode());
        assertEquals("Method Not Allowed", response.body());
        assertEquals(
                "GET",
                response.headers().firstValue("Allow").orElse("")
        );
    }

    @Test
    void responseIncludesContentTypeAndNosniffHeader()
            throws Exception {

        HttpResponse<String> response = get("/health");

        assertEquals(
                "text/plain; charset=utf-8",
                response.headers().firstValue("Content-Type").orElse("")
        );

        assertEquals(
                "nosniff",
                response.headers()
                        .firstValue("X-Content-Type-Options")
                        .orElse("")
        );
    }

    @Test
    void startingAlreadyRunningServerThrowsException() {
        assertThrows(IllegalStateException.class, server::start);
    }

    @Test
    void stopIsSafeToCallMoreThanOnce() {
        assertDoesNotThrow(() -> {
            server.stop();
            server.stop();
        });

        assertFalse(server.isRunning());
    }

    @Test
    void rejectsInvalidPorts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new OriginServer(-1)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> new OriginServer(65536)
        );
    }

    @Test
    void malformedPercentEncodingReturnsBadRequest() throws Exception {
        try (Socket socket = new Socket("127.0.0.1", server.getPort())) {
            socket.setSoTimeout(3000);

            String rawRequest =
                    "GET /reflect-query?theme=%ZZ HTTP/1.1\r\n" +
                    "Host: 127.0.0.1\r\n" +
                    "Connection: close\r\n\r\n";

            byte[] requestBytes = rawRequest.getBytes(
                    java.nio.charset.StandardCharsets.US_ASCII
            );

            socket.getOutputStream().write(requestBytes);
            socket.getOutputStream().flush();

            byte[] responseBytes = socket.getInputStream().readAllBytes();

            assertTrue(
                    responseBytes.length > 0,
                    "Server should return an HTTP response"
            );

            String response = new String(
                    responseBytes,
                    java.nio.charset.StandardCharsets.US_ASCII
            );

            assertTrue(
                    response.startsWith("HTTP/1.1 400")
                            || response.startsWith("HTTP/1.0 400"),
                    "Expected HTTP 400 but received: " + response
            );
        }
    }
    @Test
    void accountEndpointReturnsPrivateNoStoreResponse() throws Exception {
        HttpResponse<String> response = get("/account");

        assertEquals(200, response.statusCode());
        assertEquals(
                "private, no-store",
                response.headers().firstValue("Cache-Control").orElse("")
        );
        assertEquals("Demo account data", response.body());
    }
}