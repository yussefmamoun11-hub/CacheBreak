package com.cachebreak.model;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RequestDataTest {

    private RequestData createRequest() {
        return new RequestData(
                "get", "/home",
                Map.of("theme", List.of("dark", "light")),
                new HeaderBag(), "hello"
        );
    }

    @Test
    void normalizesMethodToUppercase() {
        assertEquals("GET", createRequest().method());
    }

    @Test
    void preservesPath() {
        assertEquals("/home", createRequest().path());
    }

    @Test
    void preservesRepeatedQueryValues() {
        assertEquals(List.of("dark", "light"),
                createRequest().queryParameters().get("theme"));
    }

    @Test
    void queryParametersAreImmutable() {
        RequestData request = createRequest();

        assertThrows(UnsupportedOperationException.class,
                () -> request.queryParameters().put("x", List.of("1")));

        assertThrows(UnsupportedOperationException.class,
                () -> request.queryParameters().get("theme").add("blue"));
    }

    @Test
    void bodyBytesUseUtf8() {
        RequestData request = new RequestData(
                "POST", "/home", Map.of(), new HeaderBag(), "مرحبا"
        );

        assertArrayEquals("مرحبا".getBytes(StandardCharsets.UTF_8),
                request.bodyBytes());
    }

    @Test
    void rejectsNullRequiredFields() {
        assertThrows(NullPointerException.class,
                () -> new RequestData(null, "/home", Map.of(), new HeaderBag(), ""));

        assertThrows(NullPointerException.class,
                () -> new RequestData("GET", null, Map.of(), new HeaderBag(), ""));

        assertThrows(NullPointerException.class,
                () -> new RequestData("GET", "/home", null, new HeaderBag(), ""));

        assertThrows(NullPointerException.class,
                () -> new RequestData("GET", "/home", Map.of(), null, ""));

        assertThrows(NullPointerException.class,
                () -> new RequestData("GET", "/home", Map.of(), new HeaderBag(), null));
    }

    @Test
    void rejectsPathContainingQueryString() {
        assertThrows(IllegalArgumentException.class,
                () -> new RequestData(
                        "GET", "/home?theme=dark", Map.of(), new HeaderBag(), ""));
    }

    @Test
    void copiesHeadersAtConstruction() {
        HeaderBag original = new HeaderBag();
        original.add("X-Test", "before");

        RequestData request = new RequestData(
                "GET", "/home", Map.of(), original, ""
        );

        original.set("X-Test", "after");

        assertEquals("before", request.headers().firstValue("X-Test").orElseThrow());
    }

    @Test
    void returnsDefensiveHeaderCopy() {
        RequestData request = createRequest();

        request.headers().add("X-New", "value");

        assertFalse(request.headers().contains("X-New"));
    }

    @Test
    void rejectsRelativePath() {
        assertThrows(IllegalArgumentException.class,
                () -> new RequestData(
                        "GET", "home", Map.of(), new HeaderBag(), ""
                ));
    }

    @Test
    void rejectsEmptyPath() {
        assertThrows(IllegalArgumentException.class,
                () -> new RequestData(
                        "GET", "", Map.of(), new HeaderBag(), ""
                ));
    }
}
