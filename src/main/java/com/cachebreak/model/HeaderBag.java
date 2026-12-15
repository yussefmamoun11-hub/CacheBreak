package com.cachebreak.model;

import com.cachebreak.structures.DynamicArray;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class HeaderBag {

    private final DynamicArray<HeaderEntry> entries;

    public HeaderBag() {
        this.entries = new DynamicArray<>();
    }

    public void add(String name, String value) {
        entries.add(new HeaderEntry(name, value));
    }

    public void add(HeaderEntry entry) {
        entries.add(Objects.requireNonNull(entry, "entry cannot be null"));
    }

    public void set(String name, String value) {
        HeaderEntry replacement = new HeaderEntry(name, value);

        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).hasName(name)) {
                entries.remove(i);
            }
        }

        entries.add(replacement);
    }

    public Optional<String> firstValue(String name) {
        Objects.requireNonNull(name, "name cannot be null");

        for (HeaderEntry entry : entries) {
            if (entry.hasName(name)) {
                return Optional.of(entry.value());
            }
        }

        return Optional.empty();
    }

    public List<String> allValues(String name) {
        Objects.requireNonNull(name, "name cannot be null");

        List<String> values = new ArrayList<>();

        for (HeaderEntry entry : entries) {
            if (entry.hasName(name)) {
                values.add(entry.value());
            }
        }

        return List.copyOf(values);
    }

    public boolean contains(String name) {
        return firstValue(name).isPresent();
    }

    public boolean remove(String name) {
        Objects.requireNonNull(name, "name cannot be null");

        boolean removed = false;

        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entries.get(i).hasName(name)) {
                entries.remove(i);
                removed = true;
            }
        }

        return removed;
    }

    public int size() {
        return entries.size();
    }

    public List<HeaderEntry> entries() {
        List<HeaderEntry> snapshot = new ArrayList<>();

        for (HeaderEntry entry : entries) {
            snapshot.add(entry);
        }

        return List.copyOf(snapshot);
    }

    public HeaderBag copy() {
        HeaderBag copy = new HeaderBag();

        for (HeaderEntry entry : entries) {
            copy.add(entry);
        }

        return copy;
    }
}
