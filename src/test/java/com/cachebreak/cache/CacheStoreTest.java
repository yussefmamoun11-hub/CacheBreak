package com.cachebreak.cache;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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

    @Test
    void lruMapAndListRemainConsistentAcrossMixedOperations() {
        CacheStore<String> store = new CacheStore<>(3);

        store.put("a", "alpha");
        store.put("b", "beta");
        store.put("c", "gamma");
        assertStoreStructureConsistent(store);
        assertEquals(List.of("c", "b", "a"),
                store.snapshotEntries().stream().map(CacheStore.Entry::key).toList());

        store.get("a");
        assertStoreStructureConsistent(store);
        assertEquals(List.of("a", "c", "b"),
                store.snapshotEntries().stream().map(CacheStore.Entry::key).toList());

        store.remove("c");
        assertStoreStructureConsistent(store);
        assertEquals(List.of("a", "b"),
                store.snapshotEntries().stream().map(CacheStore.Entry::key).toList());

        store.put("d", "delta");
        store.put("e", "epsilon");
        assertStoreStructureConsistent(store);
        assertEquals(List.of("e", "d", "a"),
                store.snapshotEntries().stream().map(CacheStore.Entry::key).toList());

        store.clear();
        assertStoreStructureConsistent(store);
        assertTrue(store.snapshotEntries().isEmpty());
        assertTrue(store.mostRecentlyUsedKey().isEmpty());
        assertTrue(store.leastRecentlyUsedKey().isEmpty());
    }

    @Test
    void concurrentLookupsAndInsertionsPreserveMapAndLruConsistency() throws Exception {
        CacheStore<String> store = new CacheStore<>(32);
        int workers = 6;
        int operationsPerWorker = 1500;
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);

        try {
            List<Future<?>> futures = new java.util.ArrayList<>();
            for (int worker = 0; worker < workers; worker++) {
                final int workerId = worker;
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent start");
                    }

                    for (int step = 0; step < operationsPerWorker; step++) {
                        String key = "key-" + ((workerId * 37 + step * 13) % 64);
                        switch (step % 4) {
                            case 0 -> store.put(key, workerId + ":" + step);
                            case 1 -> store.get(key);
                            case 2 -> store.peek(key);
                            case 3 -> store.remove(key);
                            default -> throw new IllegalStateException("Unexpected operation");
                        }
                    }
                    return null;
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS),
                    "Workers did not become ready in time");
            start.countDown();

            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            start.countDown();
            executor.shutdown();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS),
                    "Executor did not terminate");
        }

        assertStoreStructureConsistent(store);
        assertTrue(store.size() <= store.capacity());

        List<CacheStore.Entry<String>> snapshot = store.snapshotEntries();
        Set<String> keys = new HashSet<>();
        for (CacheStore.Entry<String> entry : snapshot) {
            assertNotNull(entry);
            assertNotNull(entry.key());
            assertNotNull(entry.value());
            assertTrue(keys.add(entry.key()), "Duplicate key in LRU snapshot: " + entry.key());
            assertTrue(store.containsKey(entry.key()),
                    "LRU snapshot contains a key absent from the map: " + entry.key());
        }
        assertEquals(store.size(), snapshot.size());
    }

    private static void assertStoreStructureConsistent(CacheStore<String> store) {
        List<CacheStore.Entry<String>> snapshot = store.snapshotEntries();
        Set<String> keys = new HashSet<>();

        assertEquals(store.size(), snapshot.size(),
                "HashMap size and LRU list size must match");
        assertTrue(snapshot.size() <= store.capacity());

        for (CacheStore.Entry<String> entry : snapshot) {
            assertNotNull(entry);
            assertNotNull(entry.key());
            assertNotNull(entry.value());
            assertTrue(keys.add(entry.key()),
                    "Duplicate key in LRU list: " + entry.key());
            assertTrue(store.containsKey(entry.key()),
                    "LRU key missing from HashMap: " + entry.key());
        }

        if (snapshot.isEmpty()) {
            assertTrue(store.mostRecentlyUsedKey().isEmpty());
            assertTrue(store.leastRecentlyUsedKey().isEmpty());
        } else {
            assertEquals(snapshot.get(0).key(), store.mostRecentlyUsedKey().orElseThrow());
            assertEquals(snapshot.get(snapshot.size() - 1).key(),
                    store.leastRecentlyUsedKey().orElseThrow());
        }
    }

}
