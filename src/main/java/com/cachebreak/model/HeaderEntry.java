package com.cachebreak.model;

import java.util.Objects;

/**
 * Immutable representation of a single HTTP header entry.
 *
 * Header names are compared case-insensitively by consumers.
 * The original name and value are preserved.
 */
public record HeaderEntry(String name, String value) {

    public HeaderEntry {
        Objects.requireNonNull(name, "Header name cannot be null");
        Objects.requireNonNull(value, "Header value cannot be null");

        if (name.isBlank()) {
            throw new IllegalArgumentException("Header name cannot be blank");
        }
    }

    public boolean hasName(String candidate) {
        return candidate != null && name.equalsIgnoreCase(candidate);
    }
}
