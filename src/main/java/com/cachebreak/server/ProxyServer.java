package com.cachebreak.server;

import com.cachebreak.cache.CacheResult;
import com.cachebreak.cache.CacheService;
import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.HeaderEntry;
import com.cachebreak.model.RequestData;
import com.cachebreak.model.ResponseData;
import com.cachebreak.model.TimelineEvent;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.function.Consumer;

/** Local reverse proxy. When CacheService is supplied, all requests pass through it. */
public class ProxyServer implements AutoCloseable {

    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "connection", "keep-alive", "proxy-authenticate",
            "proxy-authorization", "te", "trailer",
            "transfer-encoding", "upgrade", "host",
            "content-length", "expect"
    );

    private final int requestedProxyPort;
    private final int originPort;
    private final HttpClient httpClient;
    private final CacheService cacheService;
    private final Consumer<TimelineEvent> eventSink;
    private HttpServer server;

    public ProxyServer() {
        this(8080, 8081, null, event -> { });
    }

    public ProxyServer(int proxyPort, int originPort) {
        this(proxyPort, originPort, null, event -> { });
    }

    /** Constructor for the integrated CacheService-backed proxy. */
    public ProxyServer(int proxyPort, int originPort, CacheService cacheService) {
        this(proxyPort, originPort, cacheService, event -> { });
    }

    /** Constructor that also sends proxy lifecycle events to the shared timeline. */
    public ProxyServer(
            int proxyPort,
            int originPort,
            CacheService cacheService,
            Consumer<TimelineEvent> eventSink
    ) {
        validatePort(proxyPort, "Proxy");
        validatePort(originPort, "Origin");
        this.requestedProxyPort = proxyPort;
        this.originPort = originPort;
        this.cacheService = cacheService;
        this.eventSink = Objects.requireNonNull(eventSink, "eventSink cannot be null");
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    private void validatePort(int port, String name) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException(name + " port must be between 0 and 65535");
        }
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            throw new IllegalStateException("Proxy server is already started");
        }
        HttpServer candidate = HttpServer.create(
                new InetSocketAddress(InetAddress.getByName("127.0.0.1"), requestedProxyPort), 0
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
        try {
            // Health probes are operational checks, not user traffic.
            // Handle them here so they never enter CacheService or affect its counters/timeline.
            if ("/health".equals(exchange.getRequestURI().getPath())) {
                sendHealth(exchange);
                return;
            }

            if (cacheService != null) {
                forwardThroughCache(exchange);
            } else {
                forwardDirectly(exchange);
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            sendError(exchange, 502, "Bad Gateway");
        } catch (IOException | IllegalArgumentException exception) {
            sendError(exchange, 502, "Bad Gateway");
        } catch (RuntimeException exception) {
            sendError(exchange, 500, "Internal Server Error");
        } finally {
            exchange.close();
        }
    }

    private void forwardThroughCache(HttpExchange exchange) throws IOException {
        RequestData request = toRequestData(exchange);
        eventSink.accept(new TimelineEvent(
                Instant.now(),
                "REQUEST_RECEIVED",
                "Proxy received a client request",
                request.path(),
                null
        ));
        CacheResult result = cacheService.handle(request);
        ResponseData response = result.response();

        HeaderBag responseHeaders = response.headers();
        Set<String> excluded = new HashSet<>(HOP_BY_HOP_HEADERS);
        for (String connectionValue : responseHeaders.allValues("Connection")) {
            for (String token : connectionValue.split(",")) {
                excluded.add(token.trim().toLowerCase(Locale.ROOT));
            }
        }
        for (HeaderEntry header : responseHeaders.entries()) {
            if (!excluded.contains(header.name().toLowerCase(Locale.ROOT))) {
                exchange.getResponseHeaders().add(header.name(), header.value());
            }
        }
        exchange.getResponseHeaders().set("X-Cache-Status", result.status().name());
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");

        byte[] body = response.bodyBytes();
        int status = response.statusCode();
        if ("HEAD".equals(request.method()) || status == 204 || status == 304 || body.length == 0) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }


    private void sendHealth(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "GET");
            sendError(exchange, 405, "Method Not Allowed");
            return;
        }

        byte[] body = "OK".getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(200, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
    private RequestData toRequestData(HttpExchange exchange) throws IOException {
        URI uri = exchange.getRequestURI();
        String path = uri.getPath();
        if (path == null || path.isEmpty()) {
            path = "/";
        }

        Map<String, List<String>> query = parseQuery(uri.getRawQuery());
        HeaderBag headers = new HeaderBag();
        Set<String> excludedHeaders = getExcludedRequestHeaders(exchange);
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (name == null || excludedHeaders.contains(name.toLowerCase(Locale.ROOT))) {
                return;
            }
            values.forEach(value -> headers.add(name, value));
        });
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

        return new RequestData(
                exchange.getRequestMethod(), path, query, headers, body
        );
    }

    private Map<String, List<String>> parseQuery(String rawQuery) {
        Map<String, List<String>> parameters = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return parameters;
        }
        for (String pair : rawQuery.split("&", -1)) {
            int equals = pair.indexOf('=');
            String rawName = equals >= 0 ? pair.substring(0, equals) : pair;
            String rawValue = equals >= 0 ? pair.substring(equals + 1) : "";
            String name = URLDecoder.decode(rawName, StandardCharsets.UTF_8);
            String value = URLDecoder.decode(rawValue, StandardCharsets.UTF_8);
            parameters.computeIfAbsent(name, ignored -> new ArrayList<>()).add(value);
        }
        return parameters;
    }

    /** Legacy direct-forwarding path retained for existing ProxyServer callers/tests. */
    private void forwardDirectly(HttpExchange exchange) throws IOException, InterruptedException {
        String rawPath = exchange.getRequestURI().getRawPath();
        if (rawPath == null || rawPath.isEmpty()) {
            rawPath = "/";
        }
        String rawQuery = exchange.getRequestURI().getRawQuery();
        String target = "http://127.0.0.1:" + originPort + rawPath;
        if (rawQuery != null && !rawQuery.isEmpty()) {
            target += "?" + rawQuery;
        }

        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        byte[] requestBody = exchange.getRequestBody().readAllBytes();
        HttpRequest.BodyPublisher publisher = "GET".equals(method) || "HEAD".equals(method)
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(requestBody);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(target))
                .timeout(Duration.ofSeconds(10))
                .method(method, publisher);

        Set<String> excluded = getExcludedRequestHeaders(exchange);
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (name == null || excluded.contains(name.toLowerCase(Locale.ROOT))) {
                return;
            }
            for (String value : values) {
                builder.header(name, value);
            }
        });

        HttpResponse<byte[]> response = httpClient.send(
                builder.build(), HttpResponse.BodyHandlers.ofByteArray()
        );
        copyResponseHeaders(exchange, response);

        int status = response.statusCode();
        byte[] responseBody = response.body();
        if ("HEAD".equals(method) || status == 204 || status == 304 || responseBody.length == 0) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        exchange.sendResponseHeaders(status, responseBody.length);
        try (var output = exchange.getResponseBody()) {
            output.write(responseBody);
        }
    }

    private Set<String> getExcludedRequestHeaders(HttpExchange exchange) {
        Set<String> excluded = new HashSet<>(HOP_BY_HOP_HEADERS);
        List<String> connectionValues = exchange.getRequestHeaders().get("Connection");
        if (connectionValues != null) {
            for (String value : connectionValues) {
                for (String token : value.split(",")) {
                    excluded.add(token.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return excluded;
    }

    private void copyResponseHeaders(HttpExchange exchange, HttpResponse<byte[]> response) {
        Set<String> excluded = new HashSet<>(HOP_BY_HOP_HEADERS);
        response.headers().allValues("Connection").forEach(value -> {
            for (String token : value.split(",")) {
                excluded.add(token.trim().toLowerCase(Locale.ROOT));
            }
        });
        response.headers().map().forEach((name, values) -> {
            if (name == null || excluded.contains(name.toLowerCase(Locale.ROOT))) {
                return;
            }
            for (String value : values) {
                exchange.getResponseHeaders().add(name, value);
            }
        });
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
    }

    private void sendError(HttpExchange exchange, int statusCode, String message) throws IOException {
        byte[] body = message.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        exchange.sendResponseHeaders(statusCode, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }
}