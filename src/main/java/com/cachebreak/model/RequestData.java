package com.cachebreak.model;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public record RequestData(
        String method,
        String path,
        Map<String, List<String>> queryParameters,
        HeaderBag headers,
        String body
) {
    public RequestData {
        Objects.requireNonNull(method, "method cannot be null");
        Objects.requireNonNull(path, "path cannot be null");
        Objects.requireNonNull(queryParameters, "queryParameters cannot be null");
        Objects.requireNonNull(headers, "headers cannot be null");
        Objects.requireNonNull(body, "body cannot be null");

        if (method.isBlank()) {
            throw new IllegalArgumentException("method cannot be blank");
        }

        if (path.isBlank() || !path.startsWith("/")) {
            throw new IllegalArgumentException(
                    "path must be a non-empty absolute local path"
            );
        }

        method = method.toUpperCase(java.util.Locale.ROOT);

        if (path.contains("?")) {
            throw new IllegalArgumentException("path must not contain query string");
        }

        Map<String, List<String>> copy = new LinkedHashMap<>();

        queryParameters.forEach((key, values) -> {
            Objects.requireNonNull(key, "query parameter name cannot be null");
            Objects.requireNonNull(values, "query parameter values cannot be null");

            copy.put(key, Collections.unmodifiableList(new ArrayList<>(values)));
        });

        queryParameters = Collections.unmodifiableMap(copy);
        headers = headers.copy();
    }

    @Override
    public HeaderBag headers() {
        return headers.copy();
    }

    public byte[] bodyBytes() {
        return body.getBytes(StandardCharsets.UTF_8);
    }
}
