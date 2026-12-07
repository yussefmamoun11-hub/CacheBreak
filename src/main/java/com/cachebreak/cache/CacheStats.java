package com.cachebreak.cache;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class CacheStats {

    private final AtomicLong totalRequests = new AtomicLong();
    private final AtomicLong cacheHits = new AtomicLong();
    private final AtomicLong cacheMisses = new AtomicLong();
    private final AtomicLong cacheBypasses = new AtomicLong();
    private final AtomicInteger cacheSize = new AtomicInteger();

    public void recordRequest() {
        totalRequests.incrementAndGet();
    }

    public void recordHit() {
        cacheHits.incrementAndGet();
    }

    public void recordMiss() {
        cacheMisses.incrementAndGet();
    }

    public void recordBypass() {
        cacheBypasses.incrementAndGet();
    }

    public void setCacheSize(int size) {
        if (size < 0) {
            throw new IllegalArgumentException(
                    "Cache size cannot be negative"
            );
        }

        cacheSize.set(size);
    }

    public long totalRequests() {
        return totalRequests.get();
    }

    public long cacheHits() {
        return cacheHits.get();
    }

    public long cacheMisses() {
        return cacheMisses.get();
    }

    public long cacheBypasses() {
        return cacheBypasses.get();
    }

    public int cacheSize() {
        return cacheSize.get();
    }
}
