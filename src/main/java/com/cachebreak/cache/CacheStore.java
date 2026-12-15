package com.cachebreak.cache;

import com.cachebreak.structures.DoublyLinkedList;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public class CacheStore<E> {

    private final int capacity;

    private final Map<String, DoublyLinkedList.Node<Entry<E>>> entries;
    private final DoublyLinkedList<Entry<E>> lruList;

    public record Entry<E>(String key, E value) {
        public Entry {
            Objects.requireNonNull(key, "Key cannot be null");
            Objects.requireNonNull(value, "Value cannot be null");

            if (key.isBlank()) {
                throw new IllegalArgumentException("Key cannot be blank");
            }
        }
    }

    public CacheStore(int capacity) {
        if (capacity <= 0) {
            throw new IllegalArgumentException("Capacity must be positive");
        }

        this.capacity = capacity;
        this.entries = new HashMap<>();
        this.lruList = new DoublyLinkedList<>();
    }

    public synchronized Optional<E> get(String key) {
        Objects.requireNonNull(key, "Key cannot be null");

        DoublyLinkedList.Node<Entry<E>> node = entries.get(key);

        if (node == null) {
            return Optional.empty();
        }

        lruList.moveToFront(node);
        return Optional.of(node.getElement().value());
    }

    public synchronized Optional<E> peek(String key) {
        Objects.requireNonNull(key, "Key cannot be null");

        DoublyLinkedList.Node<Entry<E>> node = entries.get(key);

        return node == null
                ? Optional.empty()
                : Optional.of(node.getElement().value());
    }

    public synchronized Optional<E> put(String key, E value) {
        Objects.requireNonNull(key, "Key cannot be null");
        Objects.requireNonNull(value, "Value cannot be null");

        if (key.isBlank()) {
            throw new IllegalArgumentException("Key cannot be blank");
        }

        DoublyLinkedList.Node<Entry<E>> existing = entries.get(key);

        if (existing != null) {
            E previousValue = existing.getElement().value();

            lruList.remove(existing);
            entries.remove(key);

            addFirst(key, value);
            return Optional.of(previousValue);
        }

        Optional<E> evicted = Optional.empty();

        if (entries.size() >= capacity) {
            Entry<E> removed = lruList.removeLast();

            if (removed != null) {
                entries.remove(removed.key());
                evicted = Optional.of(removed.value());
            }
        }

        addFirst(key, value);
        return evicted;
    }

    public synchronized Optional<E> remove(String key) {
        Objects.requireNonNull(key, "Key cannot be null");

        DoublyLinkedList.Node<Entry<E>> node = entries.remove(key);

        if (node == null) {
            return Optional.empty();
        }

        E value = node.getElement().value();
        lruList.remove(node);

        return Optional.of(value);
    }

    public synchronized boolean containsKey(String key) {
        Objects.requireNonNull(key, "Key cannot be null");
        return entries.containsKey(key);
    }

    public synchronized void clear() {
        entries.clear();

        while (!lruList.isEmpty()) {
            lruList.removeLast();
        }
    }

    /**
     * Returns an immutable snapshot ordered from MRU to LRU.
     */
    public synchronized java.util.List<Entry<E>> snapshotEntries() {
        return lruList.snapshot();
    }
    public synchronized int size() {
        return entries.size();
    }

    public int capacity() {
        return capacity;
    }

    public synchronized boolean isEmpty() {
        return entries.isEmpty();
    }

    public synchronized Optional<String> leastRecentlyUsedKey() {
        Entry<E> entry = lruList.getLast();

        return entry == null
                ? Optional.empty()
                : Optional.of(entry.key());
    }

    public synchronized Optional<String> mostRecentlyUsedKey() {
        Entry<E> entry = lruList.getFirst();

        return entry == null
                ? Optional.empty()
                : Optional.of(entry.key());
    }

    private void addFirst(String key, E value) {
        Entry<E> entry = new Entry<>(key, value);
        DoublyLinkedList.Node<Entry<E>> node = lruList.addFirst(entry);
        entries.put(key, node);
    }
}
