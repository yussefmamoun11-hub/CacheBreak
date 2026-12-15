package com.cachebreak.server;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

class DashboardServerTest {

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> request(
            int port,
            String path,
            String method
    ) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path));

        if ("POST".equals(method)) {
            builder.POST(HttpRequest.BodyPublishers.noBody());
        } else {
            builder.GET();
        }

        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void shouldStartOnAvailablePort() throws IOException {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            assertTrue(dashboard.isRunning());
            assertTrue(dashboard.getPort() > 0);
        }
    }

    @Test
    void shouldExposeHealthEndpoint() throws Exception {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            HttpResponse<String> response =
                    request(dashboard.getPort(), "/api/health", "GET");

            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("\"status\":\"ok\""));
            assertTrue(response.body().contains("\"service\":\"dashboard\""));
            assertTrue(response.headers().firstValue("Content-Type")
                    .orElse("").contains("application/json"));
        }
    }

    @Test
    void shouldServeDashboardHtml() throws Exception {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            HttpResponse<String> response =
                    request(dashboard.getPort(), "/", "GET");

            assertEquals(200, response.statusCode());
            assertTrue(response.body().contains("CacheBreak"));
            assertTrue(response.headers().firstValue("Content-Type")
                    .orElse("").contains("text/html"));
        }
    }

    @Test
    void shouldServeCssResource() throws Exception {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            HttpResponse<String> response =
                    request(dashboard.getPort(), "/css/styles.css", "GET");

            assertEquals(200, response.statusCode());
            assertTrue(response.headers().firstValue("Content-Type")
                    .orElse("").contains("text/css"));
        }
    }

    @Test
    void shouldReturnNotImplementedForPendingApi() throws Exception {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            HttpResponse<String> response =
                    request(dashboard.getPort(), "/api/dashboard", "GET");

            assertEquals(501, response.statusCode());
            assertTrue(response.body().contains("not_implemented"));
        }
    }

    @Test
    void shouldRejectPostToHealthEndpoint() throws Exception {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            HttpResponse<String> response =
                    request(dashboard.getPort(), "/api/health", "POST");

            assertEquals(405, response.statusCode());
            assertEquals("GET", response.headers()
                    .firstValue("Allow").orElse(""));
        }
    }

    @Test
    void shouldReturnNotFoundForMissingStaticResource() throws Exception {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            HttpResponse<String> response =
                    request(dashboard.getPort(), "/missing.js", "GET");

            assertEquals(404, response.statusCode());
        }
    }

    @Test
    void shouldRejectDuplicateStart() throws IOException {
        try (DashboardServer dashboard = new DashboardServer(0)) {
            dashboard.start();

            assertThrows(IllegalStateException.class, dashboard::start);
        }
    }

    @Test
    void shouldStopSafely() throws IOException {
        DashboardServer dashboard = new DashboardServer(0);

        dashboard.start();
        assertTrue(dashboard.isRunning());

        dashboard.stop();
        dashboard.stop();

        assertFalse(dashboard.isRunning());
        assertEquals(-1, dashboard.getPort());
    }

    @Test
    void shouldRejectInvalidPort() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DashboardServer(65536)
        );
    }
}