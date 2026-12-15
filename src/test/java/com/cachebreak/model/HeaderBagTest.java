package com.cachebreak.model;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class HeaderBagTest {

    @Test
    void addsAndReadsHeadersCaseInsensitively() {
        HeaderBag bag = new HeaderBag();
        bag.add("Content-Type", "application/json");

        assertEquals(Optional.of("application/json"), bag.firstValue("content-type"));
        assertTrue(bag.contains("CONTENT-TYPE"));
    }

    @Test
    void preservesDuplicateHeaders() {
        HeaderBag bag = new HeaderBag();
        bag.add("Set-Cookie", "a=1");
        bag.add("Set-Cookie", "b=2");

        assertEquals(List.of("a=1", "b=2"), bag.allValues("set-cookie"));
    }

    @Test
    void setReplacesAllMatchingHeaders() {
        HeaderBag bag = new HeaderBag();
        bag.add("X-Test", "one");
        bag.add("x-test", "two");
        bag.set("X-Test", "three");

        assertEquals(List.of("three"), bag.allValues("x-test"));
    }

    @Test
    void removeDeletesAllMatchingHeaders() {
        HeaderBag bag = new HeaderBag();
        bag.add("X-Test", "one");
        bag.add("x-test", "two");

        assertTrue(bag.remove("X-Test"));
        assertFalse(bag.contains("x-test"));
        assertEquals(0, bag.size());
    }

    @Test
    void entriesReturnsImmutableSnapshot() {
        HeaderBag bag = new HeaderBag();
        bag.add("A", "1");

        List<HeaderEntry> snapshot = bag.entries();
        bag.add("B", "2");

        assertEquals(1, snapshot.size());
        assertThrows(UnsupportedOperationException.class,
                () -> snapshot.add(new HeaderEntry("C", "3")));
    }

    @Test
    void copyIsIndependent() {
        HeaderBag original = new HeaderBag();
        original.add("A", "1");

        HeaderBag copy = original.copy();
        copy.add("B", "2");

        assertEquals(1, original.size());
        assertEquals(2, copy.size());
    }

    @Test
    void rejectsNullHeaderNameAndValue() {
        HeaderBag bag = new HeaderBag();

        assertThrows(NullPointerException.class, () -> bag.add(null, "x"));
        assertThrows(NullPointerException.class, () -> bag.add("X", null));
    }
}
