package com.cachebreak.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class HeaderEntryTest {

    @Test
    void createsHeaderWithOriginalNameAndValue() {
        HeaderEntry entry = new HeaderEntry("Content-Type", "application/json");

        assertEquals("Content-Type", entry.name());
        assertEquals("application/json", entry.value());
    }

    @Test
    void rejectsNullName() {
        assertThrows(
                NullPointerException.class,
                () -> new HeaderEntry(null, "value")
        );
    }

    @Test
    void rejectsNullValue() {
        assertThrows(
                NullPointerException.class,
                () -> new HeaderEntry("X-Test", null)
        );
    }

    @Test
    void rejectsBlankName() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new HeaderEntry("   ", "value")
        );
    }

    @Test
    void comparesHeaderNamesCaseInsensitively() {
        HeaderEntry entry = new HeaderEntry("Content-Type", "text/plain");

        assertTrue(entry.hasName("content-type"));
        assertTrue(entry.hasName("CONTENT-TYPE"));
        assertFalse(entry.hasName("Content-Length"));
        assertFalse(entry.hasName(null));
    }

    @Test
    void preservesDuplicateHeaderEntriesAsSeparateValues() {
        HeaderEntry first = new HeaderEntry("Set-Cookie", "session=abc");
        HeaderEntry second = new HeaderEntry("Set-Cookie", "theme=dark");

        assertEquals(first.name(), second.name());
        assertNotEquals(first.value(), second.value());
    }
}
