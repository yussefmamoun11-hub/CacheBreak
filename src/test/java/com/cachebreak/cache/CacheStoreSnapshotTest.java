package com.cachebreak.cache;

import com.cachebreak.structures.DoublyLinkedList;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CacheStoreSnapshotTest {

    @Test
    void linkedListSnapshotIsOrderedHeadToTailAndImmutable() {
        DoublyLinkedList<String> list = new DoublyLinkedList<>();
        list.addFirst("A");
        list.addFirst("B");
        list.addFirst("C");

        List<String> snapshot = list.snapshot();

        assertEquals(List.of("C", "B", "A"), snapshot);
        assertThrows(
                UnsupportedOperationException.class,
                () -> snapshot.add("D")
        );
    }

    @Test
    void cacheStoreSnapshotIsOrderedMruToLruAndImmutable() {
        CacheStore<String> store = new CacheStore<>(3);
        store.put("A", "alpha");
        store.put("B", "bravo");
        store.put("C", "charlie");
        store.get("A");

        List<CacheStore.Entry<String>> snapshot = store.snapshotEntries();

        assertEquals(
                List.of("A", "C", "B"),
                snapshot.stream().map(CacheStore.Entry::key).toList()
        );

        assertThrows(
                UnsupportedOperationException.class,
                () -> snapshot.clear()
        );
    }

    @Test
    void snapshotRemainsDetachedAfterStoreMutation() {
        CacheStore<String> store = new CacheStore<>(2);
        store.put("A", "alpha");

        List<CacheStore.Entry<String>> snapshot = store.snapshotEntries();
        store.clear();

        assertEquals(1, snapshot.size());
        assertEquals("A", snapshot.get(0).key());
    }
}