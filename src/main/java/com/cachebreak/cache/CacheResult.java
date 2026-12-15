package com.cachebreak.cache;

import com.cachebreak.model.ResponseData;

import java.util.Objects;

public record CacheResult(
        ResponseData response,
        CacheStatus status,
        String cacheKey
) {
    public CacheResult {
        Objects.requireNonNull(response, "response cannot be null");
        Objects.requireNonNull(status, "status cannot be null");
        Objects.requireNonNull(cacheKey, "cacheKey cannot be null");

        if (status != CacheStatus.BYPASS && cacheKey.isBlank()) {
            throw new IllegalArgumentException(
                    "HIT and MISS require a cache key"
            );
        }

        response = copyResponse(response);
    }

    @Override
    public ResponseData response() {
        return copyResponse(response);
    }

    private static ResponseData copyResponse(ResponseData source) {
        return new ResponseData(
                source.statusCode(),
                source.headers().copy(),
                source.body()
        );
    }
}