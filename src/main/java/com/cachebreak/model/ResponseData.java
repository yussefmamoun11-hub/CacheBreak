package com.cachebreak.model;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

public record ResponseData(
        int statusCode,
        HeaderBag headers,
        String body
) {
    public ResponseData {
        if (statusCode < 100 || statusCode > 599) {
            throw new IllegalArgumentException("statusCode must be between 100 and 599");
        }

        Objects.requireNonNull(headers, "headers cannot be null");
        Objects.requireNonNull(body, "body cannot be null");

        headers = headers.copy();
    }

    public byte[] bodyBytes() {
        return body.getBytes(StandardCharsets.UTF_8);
    }
}
