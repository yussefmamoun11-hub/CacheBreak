package com.cachebreak.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;

public final class OriginServer implements AutoCloseable {

    public static final int DEFAULT_PORT = 8081;

    private final int configuredPort;
    private HttpServer server;

    public OriginServer() {
        this(DEFAULT_PORT);
    }

    public OriginServer(int port) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 0 and 65535");
        }

        this.configuredPort = port;
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            throw new IllegalStateException("Origin server is already running");
        }

        HttpServer candidate = HttpServer.create(
                new InetSocketAddress("127.0.0.1", configuredPort),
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
            throw new IllegalStateException("Origin server is not running");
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
        try {
            String method = exchange.getRequestMethod();

            if (!"GET".equalsIgnoreCase(method)) {
                exchange.getResponseHeaders().set("Allow", "GET");
                sendResponse(exchange, 405, "Method Not Allowed");
                return;
            }

            String path = exchange.getRequestURI().getPath();

            switch (path) {
                case "/health" ->
                        sendResponse(exchange, 200, "OK");

                case "/home" ->
                        sendResponse(exchange, 200, "CacheBreak Origin Home");

                case "/reflect" -> {
                    String forwardedHost = exchange.getRequestHeaders()
                            .getFirst("X-Forwarded-Host");

                    if (forwardedHost == null) {
                        forwardedHost = "<missing>";
                    }

                    sendResponse(
                            exchange,
                            200,
                            "X-Forwarded-Host: " + forwardedHost
                    );
                }

                case "/reflect-query" -> {
                    String theme = getFirstQueryValue(
                            exchange.getRequestURI().getRawQuery(),
                            "theme"
                    );

                    if (theme == null) {
                        theme = "default";
                    }

                    sendResponse(exchange, 200, "theme: " + theme);
                }

                case "/account" -> {
                    exchange.getResponseHeaders().set(
                            "Cache-Control",
                            "private, no-store"
                    );
                    sendResponse(exchange, 200, "Demo account data");
                }
                default ->
                        sendResponse(exchange, 404, "Not Found");
            }

        } catch (IllegalArgumentException exception) {
            sendResponse(exchange, 400, "Bad Request");
        } catch (RuntimeException exception) {
            sendResponse(exchange, 500, "Internal Server Error");
        } finally {
            exchange.close();
        }
    }

    private String getFirstQueryValue(String rawQuery, String expectedName) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }

        String[] parameters = rawQuery.split("&", -1);

        for (String parameter : parameters) {
            int separator = parameter.indexOf('=');

            String rawName = separator >= 0
                    ? parameter.substring(0, separator)
                    : parameter;

            String rawValue = separator >= 0
                    ? parameter.substring(separator + 1)
                    : "";

            String name = URLDecoder.decode(
                    rawName,
                    StandardCharsets.UTF_8
            );

            if (name.equals(expectedName)) {
                return URLDecoder.decode(
                        rawValue,
                        StandardCharsets.UTF_8
                );
            }
        }

        return null;
    }

    private void sendResponse(
            HttpExchange exchange,
            int statusCode,
            String body
    ) throws IOException {

        byte[] responseBytes = body.getBytes(StandardCharsets.UTF_8);

        exchange.getResponseHeaders().set(
                "Content-Type",
                "text/plain; charset=utf-8"
        );

        exchange.getResponseHeaders().set(
                "X-Content-Type-Options",
                "nosniff"
        );

        exchange.sendResponseHeaders(statusCode, responseBytes.length);

        try (OutputStream output = exchange.getResponseBody()) {
            output.write(responseBytes);
        }
    }

    public static void main(String[] args) throws Exception {
        int port = args.length == 0
                ? DEFAULT_PORT
                : Integer.parseInt(args[0]);

        OriginServer originServer = new OriginServer(port);
        originServer.start();

        System.out.println(
                "CacheBreak Origin Server running at http://127.0.0.1:"
                        + originServer.getPort()
        );

        Runtime.getRuntime().addShutdownHook(
                new Thread(originServer::stop)
        );

        new CountDownLatch(1).await();
    }
}