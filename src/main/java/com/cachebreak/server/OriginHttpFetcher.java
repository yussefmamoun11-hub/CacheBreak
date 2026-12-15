package com.cachebreak.server;

import com.cachebreak.cache.OriginFetcher;
import com.cachebreak.model.HeaderBag;
import com.cachebreak.model.HeaderEntry;
import com.cachebreak.model.RequestData;
import com.cachebreak.model.ResponseData;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** HTTP adapter used by CacheService to reach the local Origin server. */
public final class OriginHttpFetcher implements OriginFetcher {

    private static final Set<String> HOP_BY_HOP_HEADERS = Set.of(
            "connection", "keep-alive", "proxy-authenticate",
            "proxy-authorization", "te", "trailer",
            "transfer-encoding", "upgrade", "host",
            "content-length", "expect"
    );

    private final int originPort;
    private final HttpClient client;

    public OriginHttpFetcher(int originPort) {
        if (originPort < 1 || originPort > 65535) {
            throw new IllegalArgumentException("Origin port must be between 1 and 65535");
        }
        this.originPort = originPort;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public ResponseData fetch(RequestData request) throws IOException {
        String target = "http://127.0.0.1:" + originPort + request.path();
        String query = encodeQuery(request.queryParameters());
        if (!query.isEmpty()) {
            target += "?" + query;
        }

        HttpRequest.BodyPublisher publisher =
                "GET".equals(request.method()) || "HEAD".equals(request.method())
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(request.body(), StandardCharsets.UTF_8);

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(target))
                .timeout(Duration.ofSeconds(10))
                .method(request.method(), publisher);

        HeaderBag requestHeaders = request.headers();
        Set<String> excludedHeaders = new HashSet<>(HOP_BY_HOP_HEADERS);
        for (String connectionValue : requestHeaders.allValues("Connection")) {
            for (String token : connectionValue.split(",")) {
                excludedHeaders.add(token.trim().toLowerCase(Locale.ROOT));
            }
        }
        for (HeaderEntry header : requestHeaders.entries()) {
            String lowerName = header.name().toLowerCase(Locale.ROOT);
            if (excludedHeaders.contains(lowerName)) {
                continue;
            }
            builder.header(header.name(), header.value());
        }

        try {
            HttpResponse<String> response = client.send(
                    builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );

            HeaderBag responseHeaders = new HeaderBag();
            response.headers().map().forEach((name, values) ->
                    values.forEach(value -> responseHeaders.add(name, value))
            );

            return new ResponseData(
                    response.statusCode(),
                    responseHeaders,
                    response.body() == null ? "" : response.body()
            );
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while contacting Origin", exception);
        }
    }

    private String encodeQuery(Map<String, List<String>> parameters) {
        List<String> pairs = new ArrayList<>();
        parameters.forEach((name, values) -> {
            for (String value : values) {
                pairs.add(URLEncoder.encode(name, StandardCharsets.UTF_8)
                        + "=" + URLEncoder.encode(value, StandardCharsets.UTF_8));
            }
        });
        return String.join("&", pairs);
    }
}