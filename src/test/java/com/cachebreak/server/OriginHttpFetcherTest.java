package com.cachebreak.server;

import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.RequestData;
import com.cachebreak.model.ResponseData;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class OriginHttpFetcherTest {

    private HttpServer echoServer;
    private OriginHttpFetcher fetcher;

    @BeforeEach
    void setUp() throws IOException {
        echoServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        echoServer.createContext("/echo", exchange -> {
            byte[] requestBytes = exchange.getRequestBody().readAllBytes();
            String requestBody = new String(requestBytes, StandardCharsets.UTF_8);
            String query = exchange.getRequestURI().getRawQuery();
            String visible = exchange.getRequestHeaders().getFirst("X-Test");
            String hidden = exchange.getRequestHeaders().getFirst("X-Internal");
            String responseText = exchange.getRequestMethod() + "|"
                    + (query == null ? "" : query) + "|"
                    + requestBody + "|"
                    + (visible == null ? "missing" : visible) + "|"
                    + (hidden == null ? "missing" : hidden);
            byte[] responseBytes = responseText.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("X-Origin-Test", "present");
            exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(201, responseBytes.length);
            try (var output = exchange.getResponseBody()) {
                output.write(responseBytes);
            }
        });
        echoServer.start();
        fetcher = new OriginHttpFetcher(echoServer.getAddress().getPort());
    }

    @AfterEach
    void tearDown() {
        if (echoServer != null) {
            echoServer.stop(0);
        }
    }

    @Test
    void sendsMethodQueryHeadersAndUtf8BodyAndMapsOriginResponse() throws Exception {
        HeaderBag headers = new HeaderBag();
        headers.add("X-Test", "visible-value");
        RequestData request = new RequestData(
                "POST",
                "/echo",
                Map.of("tag", List.of("one two", "café")),
                headers,
                "payload-✓"
        );

        ResponseData response = fetcher.fetch(request);

        assertEquals(201, response.statusCode());
        assertEquals(
                "POST|tag=one+two&tag=caf%C3%A9|payload-✓|visible-value|missing",
                response.body()
        );
        assertEquals("present", response.headers().firstValue("X-Origin-Test").orElseThrow());
        assertTrue(response.headers().firstValue("Content-Type").orElseThrow()
                .contains("text/plain"));
    }

    @Test
    void removesHeadersNominatedByConnectionHeader() throws Exception {
        HeaderBag headers = new HeaderBag();
        headers.add("Connection", "X-Internal");
        headers.add("X-Internal", "must-not-be-forwarded");
        RequestData request = new RequestData(
                "GET", "/echo", Map.of(), headers, ""
        );

        ResponseData response = fetcher.fetch(request);

        assertEquals(201, response.statusCode());
        assertTrue(response.body().endsWith("|missing|missing"));
    }

    @Test
    void propagatesOriginConnectionFailureAsIOException() throws Exception {
        int unusedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            unusedPort = socket.getLocalPort();
        }
        OriginHttpFetcher unavailable = new OriginHttpFetcher(unusedPort);
        RequestData request = new RequestData(
                "GET", "/echo", Map.of(), new HeaderBag(), ""
        );

        assertThrows(IOException.class, () -> unavailable.fetch(request));
    }
}