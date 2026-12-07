package com.cachebreak.model;

import org.junit.jupiter.api.Test;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ResponseDataTest {

    @Test
    void acceptsValidStatusCodes() {
        assertEquals(200, new ResponseData(200, new HeaderBag(), "OK").statusCode());
        assertEquals(404, new ResponseData(404, new HeaderBag(), "Not Found").statusCode());
    }

    @Test
    void rejectsStatusBelow100() {
        assertThrows(IllegalArgumentException.class,
                () -> new ResponseData(99, new HeaderBag(), ""));
    }

    @Test
    void rejectsStatusAbove599() {
        assertThrows(IllegalArgumentException.class,
                () -> new ResponseData(600, new HeaderBag(), ""));
    }

    @Test
    void rejectsNullHeadersAndBody() {
        assertThrows(NullPointerException.class,
                () -> new ResponseData(200, null, ""));

        assertThrows(NullPointerException.class,
                () -> new ResponseData(200, new HeaderBag(), null));
    }

    @Test
    void copiesHeadersDefensively() {
        HeaderBag original = new HeaderBag();
        original.add("X-Test", "before");

        ResponseData response = new ResponseData(200, original, "OK");
        original.set("X-Test", "after");

        assertEquals("before", response.headers().firstValue("X-Test").orElseThrow());
    }

    @Test
    void responseHeaderCopyIsIndependent() {
        HeaderBag original = new HeaderBag();
        original.add("X-Test", "one");

        ResponseData response = new ResponseData(200, original, "OK");
        response.headers().add("Another", "two");

        assertEquals(1, original.size());
        assertEquals(2, response.headers().size());
    }

    @Test
    void bodyBytesUseUtf8() {
        ResponseData response = new ResponseData(200, new HeaderBag(), "مرحبا");

        assertArrayEquals("مرحبا".getBytes(StandardCharsets.UTF_8),
                response.bodyBytes());
    }
}
