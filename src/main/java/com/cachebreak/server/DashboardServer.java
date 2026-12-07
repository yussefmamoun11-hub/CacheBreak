package com.cachebreak.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Local dashboard web server.
 *
 * Serves the static dashboard and exposes a health endpoint.
 * Business API endpoints remain explicitly unavailable until integration.
 */
public class DashboardServer implements AutoCloseable {

    private static final String API_PREFIX = "/api/";
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            ".html", "text/html; charset=utf-8",
            ".css", "text/css; charset=utf-8",
            ".js", "application/javascript; charset=utf-8",
            ".json", "application/json; charset=utf-8",
            ".svg", "image/svg+xml",
            ".png", "image/png",
            ".ico", "image/x-icon"
    );

    private final int requestedPort;
    private HttpServer server;

    public DashboardServer() {
        this(8082);
    }

    public DashboardServer(int port) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535");
        }
        this.requestedPort = port;
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            throw new IllegalStateException("Dashboard server is already started");
        }

        HttpServer candidate = HttpServer.create(
                new InetSocketAddress(InetAddress.getByName("127.0.0.1"), requestedPort),
                0
        );

        candidate.createContext("/", this::handleRequest);
        candidate.start();
        server = candidate;
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    public synchronized int getPort() {
        if (server == null) {
            return -1;
        }
        return server.getAddress().getPort();
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    @Override
    public void close() {
        stop();
    }

    private void handleRequest(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();

        if (path == null || path.isBlank()) {
            path = "/";
        }

        if (path.startsWith(API_PREFIX) || path.equals("/api")) {
            handleApi(exchange, path);
            return;
        }

        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendText(exchange, 405, "Method Not Allowed");
            return;
        }

        serveStaticResource(exchange, path);
    }

    private void handleApi(HttpExchange exchange, String path) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendJson(exchange, 405,
                    "{\"status\":\"error\",\"message\":\"Method Not Allowed\"}");
            return;
        }

        if ("/api/health".equals(path)) {
            sendJson(exchange, 200,
                    "{\"status\":\"ok\",\"service\":\"dashboard\"}");
            return;
        }

        sendJson(exchange, 501,
                "{\"status\":\"not_implemented\",\"message\":\"API endpoint pending integration\"}");
    }

    private void serveStaticResource(HttpExchange exchange, String path) throws IOException {
        String resourcePath = "/static" + ("/".equals(path) ? "/index.html" : path);

        if (resourcePath.contains("..") || resourcePath.contains("\\")) {
            sendText(exchange, 400, "Invalid resource path");
            return;
        }

        try (InputStream input = DashboardServer.class.getResourceAsStream(resourcePath)) {
            if (input == null) {
                sendText(exchange, 404, "Not Found");
                return;
            }

            byte[] content = input.readAllBytes();
            exchange.getResponseHeaders().set(
                    "Content-Type",
                    contentTypeFor(resourcePath)
            );
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.sendResponseHeaders(200, content.length);

            try (var output = exchange.getResponseBody()) {
                output.write(content);
            }
        }
    }

    private String contentTypeFor(String path) {
        String lowerPath = path.toLowerCase();

        for (Map.Entry<String, String> entry : CONTENT_TYPES.entrySet()) {
            if (lowerPath.endsWith(entry.getKey())) {
                return entry.getValue();
            }
        }

        return "application/octet-stream";
    }

    private void sendText(HttpExchange exchange, int status, String body)
            throws IOException {
        sendResponse(exchange, status, "text/plain; charset=utf-8", body);
    }

    private void sendJson(HttpExchange exchange, int status, String body)
            throws IOException {
        sendResponse(exchange, status, "application/json; charset=utf-8", body);
    }

    private void sendResponse(
            HttpExchange exchange,
            int status,
            String contentType,
            String body
    ) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);

        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    public static void main(String[] args) throws IOException {
        DashboardServer dashboard = new DashboardServer();
        dashboard.start();

        System.out.println(
                "CacheBreak Dashboard running at http://127.0.0.1:"
                        + dashboard.getPort()
        );

        Runtime.getRuntime().addShutdownHook(new Thread(dashboard::stop));
    }
}