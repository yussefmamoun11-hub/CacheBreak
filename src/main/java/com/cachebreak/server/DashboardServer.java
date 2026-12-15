package com.cachebreak.server;

import com.cachebreak.attack.AttackSimulator;
import com.cachebreak.cache.CacheEntrySnapshot;
import com.cachebreak.cache.CacheService;
import com.cachebreak.cache.CacheStats;
import com.cachebreak.cache.SecurityMode;
import com.cachebreak.logging.TimelineLogger;
import com.cachebreak.model.TimelineEvent;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/** Local dashboard static server and CacheService-backed Day 2 API. */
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
    private final CacheService cacheService;
    private final TimelineLogger timelineLogger;
    private final OriginServer originServer;
    private final ProxyServer proxyServer;
    private final AttackSimulator attackSimulator;
    private final java.util.ArrayDeque<ExternalAttackRun> externalAttackRuns = new java.util.ArrayDeque<>();
    private final HttpClient healthClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(700))
            .build();
    private HttpServer server;

    public DashboardServer() {
        this(8082);
    }

    public DashboardServer(int port) {
        this(port, null, null, null, null);
    }

    /** Constructor used by Main to expose live cache, mode, inspector and timeline data. */
    public DashboardServer(
            int port,
            CacheService cacheService,
            TimelineLogger timelineLogger,
            OriginServer originServer,
            ProxyServer proxyServer
    ) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535");
        }
        if (cacheService != null) {
            Objects.requireNonNull(timelineLogger, "timelineLogger cannot be null");
            Objects.requireNonNull(originServer, "originServer cannot be null");
            Objects.requireNonNull(proxyServer, "proxyServer cannot be null");
        }
        this.requestedPort = port;
        this.cacheService = cacheService;
        this.timelineLogger = timelineLogger;
        this.originServer = originServer;
        this.proxyServer = proxyServer;
        this.attackSimulator = cacheService == null
                ? null
                : new AttackSimulator(proxyServer.getPort(), cacheService, timelineLogger);
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            throw new IllegalStateException("Dashboard server is already started");
        }
        HttpServer candidate = HttpServer.create(
                new InetSocketAddress(InetAddress.getByName("127.0.0.1"), requestedPort), 0
        );
        candidate.createContext("/", this::handleRequest);
        candidate.start();
        server = candidate;
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    public synchronized int getPort() {
        return server == null ? -1 : server.getAddress().getPort();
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
            try {
                handleApi(exchange, path);
            } catch (RuntimeException exception) {
                sendErrorEnvelope(exchange, 500, "Internal Server Error");
            }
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
        if (cacheService == null) {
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
            return;
        }

        switch (path) {
            case "/api/health" -> {
                if (!requireMethod(exchange, "GET")) return;
                boolean dashboardUp = isRunning();
                boolean originUp = probe(originServer.getPort(), "/health");
                boolean proxyUp = probe(proxyServer.getPort(), "/health");
                String data = "{\"dashboard\":" + json(dashboardUp ? "UP" : "DOWN")
                        + ",\"origin\":" + json(originUp ? "UP" : "DOWN")
                        + ",\"proxy\":" + json(proxyUp ? "UP" : "DOWN") + "}";
                sendEnvelope(exchange, dashboardUp && originUp && proxyUp ? 200 : 503,
                        data, "Health check completed");
            }
            case "/api/dashboard" -> {
                if (!requireMethod(exchange, "GET")) return;
                CacheStats stats = cacheService.getStats();
                String data = "{\"mode\":" + json(cacheService.getMode().name())
                        + ",\"totalRequests\":" + stats.totalRequests()
                        + ",\"cacheHits\":" + stats.cacheHits()
                        + ",\"cacheMisses\":" + stats.cacheMisses()
                        + ",\"cacheBypasses\":" + stats.cacheBypasses()
                        + ",\"cacheSize\":" + stats.cacheSize() + "}";
                sendEnvelope(exchange, 200, data, "Dashboard statistics retrieved");
            }
            case "/api/cache" -> {
                if (!requireMethod(exchange, "GET")) return;
                StringBuilder data = new StringBuilder("[");
                boolean first = true;
                for (CacheEntrySnapshot entry : cacheService.getEntries()) {
                    if (!first) data.append(',');
                    first = false;
                    data.append("{\"key\":").append(json(entry.key()))
                            .append(",\"path\":").append(json(entry.path()))
                            .append(",\"status\":").append(entry.statusCode())
                            .append(",\"remainingTtlSeconds\":").append(entry.remainingTtlSeconds())
                            .append(",\"lruPosition\":").append(entry.lruPosition())
                            .append(",\"bodyPreview\":").append(json(entry.bodyPreview()))
                            .append('}');
                }
                data.append(']');
                sendEnvelope(exchange, 200, data.toString(), "Cache entries retrieved");
            }
            case "/api/cache/clear" -> {
                if (!requireMethod(exchange, "POST")) return;
                cacheService.clear();
                int remaining = cacheService.getEntries().size();
                sendEnvelope(exchange, 200,
                        "{\"cleared\":true,\"remainingEntries\":" + remaining + "}",
                        "Cache cleared");
            }
            case "/api/mode" -> handleMode(exchange);
            case "/api/attack/header" ->
                    handleAttack(exchange, true);
            case "/api/attack/query" ->
                    handleAttack(exchange, false);
            case "/api/attack/runs" -> handleExternalAttackRuns(exchange);
            case "/api/timeline" -> {
                if (!requireMethod(exchange, "GET")) return;
                StringBuilder data = new StringBuilder("[");
                boolean first = true;
                for (TimelineEvent event : timelineLogger.getEvents()) {
                    if (!first) data.append(',');
                    first = false;
                    data.append("{\"timestamp\":").append(json(event.timestamp().toString()))
                            .append(",\"type\":").append(json(event.type()))
                            .append(",\"description\":").append(json(event.description()))
                            .append(",\"path\":").append(json(event.path()))
                            .append(",\"cacheKey\":").append(json(event.cacheKey()))
                            .append('}');
                }
                data.append(']');
                sendEnvelope(exchange, 200, data.toString(), "Timeline events retrieved");
            }
            default -> sendErrorEnvelope(exchange, 404, "Resource not found");
        }
    }

    private void handleAttack(HttpExchange exchange, boolean headerAttack)
            throws IOException {

        if (!requireMethod(exchange, "POST")) {
            return;
        }

        String body = new String(
                exchange.getRequestBody().readAllBytes(),
                StandardCharsets.UTF_8
        );

        final String attackerValue;

        try {
            attackerValue = AttackRequestParser.parse(body);
        } catch (IllegalArgumentException exception) {
            sendErrorEnvelope(exchange, 400, "Invalid attack request");
            return;
        }

        try {
            AttackSimulator.AttackResult result = headerAttack
                    ? attackSimulator.runHeaderAttack(attackerValue)
                    : attackSimulator.runQueryAttack(attackerValue);

            StringBuilder data = new StringBuilder("{");

            data.append("\"attackType\":").append(json(result.attackType()));
            data.append(",\"mode\":").append(json(result.mode()));
            data.append(",\"attackerHttpStatus\":").append(result.attackerHttpStatus());
            data.append(",\"victimHttpStatus\":").append(result.victimHttpStatus());
            data.append(",\"attackerCacheStatus\":").append(json(result.attackerCacheStatus()));
            data.append(",\"victimCacheStatus\":").append(json(result.victimCacheStatus()));
            data.append(",\"attackerCacheKey\":").append(json(result.attackerCacheKey()));
            data.append(",\"victimCacheKey\":").append(json(result.victimCacheKey()));
            data.append(",\"attackerResponse\":").append(json(result.attackerResponse()));
            data.append(",\"victimResponse\":").append(json(result.victimResponse()));
            data.append(",\"attackSuccessful\":").append(result.attackSuccessful());
            data.append(",\"evidence\":[");

            for (int index = 0; index < result.evidence().size(); index++) {
                if (index > 0) {
                    data.append(',');
                }
                data.append(json(result.evidence().get(index)));
            }

            data.append("]}");

            sendEnvelope(
                    exchange,
                    200,
                    data.toString(),
                    "Attack simulation completed"
            );

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            sendErrorEnvelope(exchange, 500, "Attack simulation failed");
        } catch (IOException | RuntimeException exception) {
            sendErrorEnvelope(exchange, 500, "Attack simulation failed");
        }
    }
    private void handleExternalAttackRuns(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase(java.util.Locale.ROOT);

        if ("GET".equals(method)) {
            java.util.List<ExternalAttackRun> snapshot;
            synchronized (externalAttackRuns) {
                snapshot = new java.util.ArrayList<>(externalAttackRuns);
            }
            StringBuilder data = new StringBuilder("[");
            for (int i = 0; i < snapshot.size(); i++) {
                if (i > 0) data.append(',');
                data.append(externalAttackRunJson(snapshot.get(i)));
            }
            data.append(']');
            sendEnvelope(exchange, 200, data.toString(), "External attack runs retrieved");
            return;
        }

        if (!"POST".equals(method)) {
            exchange.getResponseHeaders().set("Allow", "GET, POST");
            sendErrorEnvelope(exchange, 405, "Method Not Allowed");
            return;
        }

        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        if (body.length() > 200_000) {
            sendErrorEnvelope(exchange, 413, "Attack run payload is too large");
            return;
        }

        try {
            java.util.Map<String, String> fields = parseAttackRunForm(body);
            String runId = requiredAttackField(fields, "runId", 64);
            String attackType = requiredAttackField(fields, "attackType", 10).toUpperCase(java.util.Locale.ROOT);
            String mode = requiredAttackField(fields, "mode", 16).toUpperCase(java.util.Locale.ROOT);
            String attackerValue = requiredAttackField(fields, "attackerValue", 200);
            int attackerHttp = Integer.parseInt(requiredAttackField(fields, "attackerHttpStatus", 3));
            int victimHttp = Integer.parseInt(requiredAttackField(fields, "victimHttpStatus", 3));
            String attackerStatus = requiredAttackField(fields, "attackerCacheStatus", 8).toUpperCase(java.util.Locale.ROOT);
            String victimStatus = requiredAttackField(fields, "victimCacheStatus", 8).toUpperCase(java.util.Locale.ROOT);
            String attackerKey = requiredAttackField(fields, "attackerCacheKey", 2048);
            String victimKey = requiredAttackField(fields, "victimCacheKey", 2048);
            String attackerResponse = fields.getOrDefault("attackerResponse", "");
            String victimResponse = fields.getOrDefault("victimResponse", "");

            if (!runId.matches("[A-Za-z0-9_-]{1,64}")
                    || !("HEADER".equals(attackType) || "QUERY".equals(attackType))
                    || !("VULNERABLE".equals(mode) || "SECURE".equals(mode))
                    || attackerHttp < 200 || attackerHttp > 599
                    || victimHttp < 200 || victimHttp > 599
                    || !("HIT".equals(attackerStatus) || "MISS".equals(attackerStatus))
                    || !("HIT".equals(victimStatus) || "MISS".equals(victimStatus))
                    || attackerValue.contains("\r") || attackerValue.contains("\n")
                    || attackerResponse.length() > 80_000 || victimResponse.length() > 80_000) {
                throw new IllegalArgumentException("Invalid attack run fields");
            }

            String path = "HEADER".equals(attackType) ? "/reflect" : "/reflect-query";
            boolean sameKey = attackerKey.equals(victimKey);
            boolean victimContains = victimResponse.contains(attackerValue);
            boolean successful = "VULNERABLE".equals(mode)
                    && attackerHttp >= 200 && attackerHttp < 300
                    && victimHttp >= 200 && victimHttp < 300
                    && "MISS".equals(attackerStatus)
                    && "HIT".equals(victimStatus)
                    && sameKey
                    && victimContains;

            ExternalAttackRun run = new ExternalAttackRun(
                    runId,
                    java.time.Instant.now().toString(),
                    attackType,
                    mode,
                    attackerValue,
                    attackerHttp,
                    victimHttp,
                    attackerStatus,
                    victimStatus,
                    attackerKey,
                    victimKey,
                    attackerResponse,
                    victimResponse,
                    sameKey,
                    victimContains,
                    successful
            );

            synchronized (externalAttackRuns) {
                externalAttackRuns.addFirst(run);
                while (externalAttackRuns.size() > 25) {
                    externalAttackRuns.removeLast();
                }
            }

            timelineLogger.add(new TimelineEvent(
                    java.time.Instant.now(),
                    "ATTACK_COMPLETED",
                    "External Red Team " + attackType + " run " + runId
                            + " registered. Successful: " + successful,
                    path,
                    victimKey
            ));

            sendEnvelope(exchange, 201, externalAttackRunJson(run), "External attack run recorded");
        } catch (IllegalArgumentException exception) {
            sendErrorEnvelope(exchange, 400, "Invalid external attack run: " + exception.getMessage());
        }
    }

    private java.util.Map<String, String> parseAttackRunForm(String body) {
        java.util.Map<String, String> values = new java.util.LinkedHashMap<>();
        if (body == null || body.isBlank()) {
            throw new IllegalArgumentException("Empty form body");
        }
        for (String pair : body.split("&", -1)) {
            int equals = pair.indexOf('=');
            if (equals <= 0) throw new IllegalArgumentException("Malformed form field");
            String key = java.net.URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8);
            String value = java.net.URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
            if (values.putIfAbsent(key, value) != null) {
                throw new IllegalArgumentException("Duplicate form field: " + key);
            }
        }
        return values;
    }

    private String requiredAttackField(java.util.Map<String, String> fields, String name, int maxLength) {
        String value = fields.get(name);
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException("Missing or invalid " + name);
        }
        return value;
    }

    private String externalAttackRunJson(ExternalAttackRun run) {
        return "{"
                + "\"runId\":" + json(run.runId())
                + ",\"recordedAt\":" + json(run.recordedAt())
                + ",\"attackType\":" + json(run.attackType())
                + ",\"mode\":" + json(run.mode())
                + ",\"attackerValue\":" + json(run.attackerValue())
                + ",\"attackerHttpStatus\":" + run.attackerHttpStatus()
                + ",\"victimHttpStatus\":" + run.victimHttpStatus()
                + ",\"attackerCacheStatus\":" + json(run.attackerCacheStatus())
                + ",\"victimCacheStatus\":" + json(run.victimCacheStatus())
                + ",\"attackerCacheKey\":" + json(run.attackerCacheKey())
                + ",\"victimCacheKey\":" + json(run.victimCacheKey())
                + ",\"attackerResponse\":" + json(run.attackerResponse())
                + ",\"victimResponse\":" + json(run.victimResponse())
                + ",\"sameKey\":" + run.sameKey()
                + ",\"victimContainsAttackerValue\":" + run.victimContainsAttackerValue()
                + ",\"attackSuccessful\":" + run.attackSuccessful()
                + "}";
    }

    private record ExternalAttackRun(
            String runId,
            String recordedAt,
            String attackType,
            String mode,
            String attackerValue,
            int attackerHttpStatus,
            int victimHttpStatus,
            String attackerCacheStatus,
            String victimCacheStatus,
            String attackerCacheKey,
            String victimCacheKey,
            String attackerResponse,
            String victimResponse,
            boolean sameKey,
            boolean victimContainsAttackerValue,
            boolean attackSuccessful
    ) { }
    private void handleMode(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase(java.util.Locale.ROOT);
        if ("GET".equals(method)) {
            sendEnvelope(exchange, 200,
                    "{\"mode\":" + json(cacheService.getMode().name()) + "}",
                    "Current mode retrieved");
            return;
        }
        if (!"POST".equals(method)) {
            exchange.getResponseHeaders().set("Allow", "GET, POST");
            sendErrorEnvelope(exchange, 405, "Method Not Allowed");
            return;
        }

        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        try {
            String requestedMode = ModeRequestParser.parse(body);
            SecurityMode mode = SecurityMode.valueOf(
                    requestedMode.toUpperCase(java.util.Locale.ROOT)
            );
            boolean modeChanged = cacheService.getMode() != mode;
            cacheService.setMode(mode);
            String data = "{\"mode\":" + json(cacheService.getMode().name())
                    + ",\"cacheCleared\":" + modeChanged + "}";
            sendEnvelope(exchange, 200, data, "Security mode updated");
        } catch (IllegalArgumentException exception) {
            sendErrorEnvelope(exchange, 400, "Invalid JSON or security mode");
        }
    }

    private boolean requireMethod(HttpExchange exchange, String expected) throws IOException {
        if (expected.equalsIgnoreCase(exchange.getRequestMethod())) {
            return true;
        }
        exchange.getResponseHeaders().set("Allow", expected);
        sendErrorEnvelope(exchange, 405, "Method Not Allowed");
        return false;
    }

    private boolean probe(int port, String path) {
        if (port < 1) return false;
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:" + port + path))
                    .timeout(Duration.ofMillis(900))
                    .GET()
                    .build();
            HttpResponse<Void> response = healthClient.send(
                    request, HttpResponse.BodyHandlers.discarding()
            );
            return response.statusCode() >= 200 && response.statusCode() < 500;
        } catch (IOException exception) {
            return false;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private String json(String value) {
        if (value == null) return "null";
        StringBuilder output = new StringBuilder("\"");
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            switch (character) {
                case '"' -> output.append("\\\"");
                case '\\' -> output.append("\\\\");
                case '\b' -> output.append("\\b");
                case '\f' -> output.append("\\f");
                case '\n' -> output.append("\\n");
                case '\r' -> output.append("\\r");
                case '\t' -> output.append("\\t");
                default -> {
                    if (character < 0x20) {
                        output.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) character));
                    } else {
                        output.append(character);
                    }
                }
            }
        }
        return output.append('"').toString();
    }

    private void sendEnvelope(HttpExchange exchange, int status, String data, String message)
            throws IOException {
        sendJson(exchange, status,
                "{\"success\":true,\"data\":" + data
                        + ",\"message\":" + json(message) + "}");
    }

    private void sendErrorEnvelope(HttpExchange exchange, int status, String message)
            throws IOException {
        sendJson(exchange, status,
                "{\"success\":false,\"data\":null,\"message\":" + json(message) + "}");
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
            exchange.getResponseHeaders().set("Content-Type", contentTypeFor(resourcePath));
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.sendResponseHeaders(200, content.length);
            try (var output = exchange.getResponseBody()) {
                output.write(content);
            }
        }
    }

    private String contentTypeFor(String path) {
        String lowerPath = path.toLowerCase(java.util.Locale.ROOT);
        for (Map.Entry<String, String> entry : CONTENT_TYPES.entrySet()) {
            if (lowerPath.endsWith(entry.getKey())) return entry.getValue();
        }
        return "application/octet-stream";
    }

    private void sendText(HttpExchange exchange, int status, String body) throws IOException {
        sendResponse(exchange, status, "text/plain; charset=utf-8", body);
    }

    private void sendJson(HttpExchange exchange, int status, String body) throws IOException {
        sendResponse(exchange, status, "application/json; charset=utf-8", body);
    }

    private void sendResponse(HttpExchange exchange, int status, String contentType, String body)
            throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(status, bytes.length);
        try (var output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }
}