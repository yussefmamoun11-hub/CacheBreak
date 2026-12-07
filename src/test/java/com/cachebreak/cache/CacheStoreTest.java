package com.cachebreak.cache;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CacheStoreTest {

    @Test
    void startsEmpty() {
        CacheStore<String> store = new CacheStore<>(3);

        assertTrue(store.isEmpty());
        assertEquals(0, store.size());
    }

    @Test
    void storesAndRetrievesValues() {
        CacheStore<String> store = new CacheStore<>(3);

        store.put("a", "alpha");

        assertEquals(Optional.of("alpha"), store.get("a"));
        assertEquals(1, store.size());
    }

    @Test
    void missingKeyReturnsEmpty() {
        CacheStore<String> store = new CacheStore<>(3);

        assertTrue(store.get("missing").isEmpty());
    }

    @Test
    void getMovesEntryToMostRecentlyUsed() {
        CacheStore<String> store = new CacheStore<>(3);

        store.put("a", "alpha");
        store.put("b", "beta");
        store.put("c", "gamma");

        assertEquals(Optional.of("alpha"), store.get("a"));
        assertEquals(Optional.of("a"), store.mostRecentlyUsedKey());
        assertEquals(Optional.of("b"), store.leastRecentlyUsedKey());
    }

    @Test
    void peekDoesNotChangeLruOrder() {
        CacheStore<String> store = new CacheStore<>(2);

        store.put("a", "alpha");
        store.put("b", "beta");

        store.peek("a");

        assertEquals(Optional.of("a"), store.leastRecentlyUsedKey());
    }

    @Test
    void evictsLeastRecentlyUsedWhenCapacityIsReached() {
        CacheStore<String> store = new CacheStore<>(2);

        store.put("a", "alpha");
        store.put("b", "beta");

        Optional<String> evicted = store.put("c", "gamma");

        assertEquals(Optional.of("alpha"), evicted);
        assertFalse(store.containsKey("a"));
        assertTrue(store.containsKey("b"));
        assertTrue(store.containsKey("c"));
        assertEquals(2, store.size());
    }

    @Test
    void updatingExistingKeyDoesNotIncreaseSize() {
        CacheStore<String> store = new CacheStore<>(2);

        store.put("a", "old");
        store.put("b", "beta");

        Optional<String> previous = store.put("a", "new");

        assertEquals(Optional.of("old"), previous);
        assertEquals(2, store.size());
        assertEquals(Optional.of("new"), store.get("a"));
        assertEquals(Optional.of("b"), store.leastRecentlyUsedKey());
    }

    @Test
    void removeDeletesEntry() {
        CacheStore<String> store = new CacheStore<>(2);

        store.put("a", "alpha");

        assertEquals(Optional.of("alpha"), store.remove("a"));
        assertFalse(store.containsKey("a"));
        assertEquals(0, store.size());
    }

    @Test
    void removingMissingKeyReturnsEmpty() {
        CacheStore<String> store = new CacheStore<>(2);

        assertTrue(store.remove("missing").isEmpty());
    }

    @Test
    void clearRemovesAllEntries() {
        CacheStore<String> store = new CacheStore<>(3);

        store.put("a", "alpha");
        store.put("b", "beta");
        store.clear();

        assertTrue(store.isEmpty());
        assertEquals(0, store.size());
        assertTrue(store.get("a").isEmpty());
        assertTrue(store.get("b").isEmpty());
    }

    @Test
    void rejectsZeroCapacity() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheStore<>(0)
        );
    }

    @Test
    void rejectsNegativeCapacity() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CacheStore<>(-1)
        );
    }

    @Test
    void rejectsNullKey() {
        CacheStore<String> store = new CacheStore<>(2);

        assertThrows(
                NullPointerException.class,
                () -> store.put(null, "value")
        );
    }

    @Test
    void rejectsNullValue() {
        CacheStore<String> store = new CacheStore<>(2);

        assertThrows(
                NullPointerException.class,
                () -> store.put("key", null)
        );
    }

    @Test
    void rejectsBlankKey() {
        CacheStore<String> store = new CacheStore<>(2);

        assertThrows(
                IllegalArgumentException.class,
                () -> store.put(" ", "value")
        );
    }

    @Test
    void reportsCapacity() {
        CacheStore<String> store = new CacheStore<>(5);

        assertEquals(5, store.capacity());
    }
}
