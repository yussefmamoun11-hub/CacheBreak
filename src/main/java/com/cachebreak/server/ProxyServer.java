package com.cachebreak.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Local-only HTTP reverse proxy.
 *
 * Forwards HTTP requests to the configured Origin Server.
 * Cache integration is intentionally excluded from this component.
 */
public class ProxyServer implements AutoCloseable {

    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "connection",
            "keep-alive",
            "proxy-authenticate",
            "proxy-authorization",
            "te",
            "trailer",
            "transfer-encoding",
            "upgrade",
            "host",
            "content-length",
            "expect"
    );

    private final int requestedProxyPort;
    private final int originPort;
    private final HttpClient httpClient;

    private HttpServer server;

    public ProxyServer() {
        this(8080, 8081);
    }

    public ProxyServer(int proxyPort, int originPort) {
        validatePort(proxyPort, "Proxy");
        validatePort(originPort, "Origin");

        this.requestedProxyPort = proxyPort;
        this.originPort = originPort;

        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    private void validatePort(int port, String name) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException(
                    name + " port must be between 0 and 65535"
            );
        }
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            throw new IllegalStateException("Proxy server is already started");
        }

        HttpServer candidate = HttpServer.create(
                new InetSocketAddress(
                        InetAddress.getByName("127.0.0.1"),
                        requestedProxyPort
                ),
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
            forwardRequest(exchange);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            sendError(exchange, 502, "Bad Gateway");
        } catch (IOException | IllegalArgumentException exception) {
            sendError(exchange, 502, "Bad Gateway");
        }
    }

    private void forwardRequest(HttpExchange exchange)
            throws IOException, InterruptedException {

        String rawPath = exchange.getRequestURI().getRawPath();

        if (rawPath == null || rawPath.isEmpty()) {
            rawPath = "/";
        }

        String rawQuery = exchange.getRequestURI().getRawQuery();

        String target = "http://127.0.0.1:" + originPort + rawPath;

        if (rawQuery != null && !rawQuery.isEmpty()) {
            target += "?" + rawQuery;
        }

        URI targetUri = URI.create(target);

        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);

        byte[] requestBody = exchange.getRequestBody().readAllBytes();

        HttpRequest.BodyPublisher bodyPublisher;

        if ("GET".equals(method) || "HEAD".equals(method)) {
            bodyPublisher = HttpRequest.BodyPublishers.noBody();
        } else {
            bodyPublisher = HttpRequest.BodyPublishers.ofByteArray(requestBody);
        }

        HttpRequest.Builder requestBuilder = HttpRequest.newBuilder()
                .uri(targetUri)
                .timeout(Duration.ofSeconds(10))
                .method(method, bodyPublisher);

        Set<String> excludedHeaders = getExcludedRequestHeaders(exchange);

        exchange.getRequestHeaders().forEach((name, values) -> {
            if (name == null || excludedHeaders.contains(name.toLowerCase(Locale.ROOT))) {
                return;
            }

            for (String value : values) {
                requestBuilder.header(name, value);
            }
        });

        HttpResponse<byte[]> originResponse = httpClient.send(
                requestBuilder.build(),
                HttpResponse.BodyHandlers.ofByteArray()
        );

        copyResponseHeaders(exchange, originResponse);

        int statusCode = originResponse.statusCode();
        byte[] responseBody = originResponse.body();

        if ("HEAD".equals(method) || statusCode == 204 || statusCode == 304) {
            exchange.sendResponseHeaders(statusCode, -1);
            exchange.close();
            return;
        }

        exchange.sendResponseHeaders(statusCode, responseBody.length);

        try (var output = exchange.getResponseBody()) {
            output.write(responseBody);
        }
    }

    private Set<String> getExcludedRequestHeaders(HttpExchange exchange) {
        Set<String> excluded = new HashSet<>(HOP_BY_HOP_HEADERS);

        List<String> connectionValues =
                exchange.getRequestHeaders().get("Connection");

        if (connectionValues != null) {
            for (String value : connectionValues) {
                for (String token : value.split(",")) {
                    excluded.add(token.trim().toLowerCase(Locale.ROOT));
                }
            }
        }

        return excluded;
    }

    private void copyResponseHeaders(
            HttpExchange exchange,
            HttpResponse<byte[]> response
    ) {
        Set<String> excluded = new HashSet<>(HOP_BY_HOP_HEADERS);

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

    private void sendError(
            HttpExchange exchange,
            int statusCode,
            String message
    ) throws IOException {
        byte[] body = message.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type",
                "text/plain; charset=utf-8"
        );

        exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");

        exchange.sendResponseHeaders(statusCode, body.length);

        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    public static void main(String[] args) throws IOException {
        ProxyServer proxy = new ProxyServer();
        proxy.start();

        System.out.println(
                "CacheBreak Proxy running at http://127.0.0.1:"
                        + proxy.getPort()
        );

        Runtime.getRuntime().addShutdownHook(new Thread(proxy::stop));
    }
}