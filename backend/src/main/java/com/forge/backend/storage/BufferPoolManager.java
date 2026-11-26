package com.forge.backend.storage;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

@Component
public class BufferPoolManager {

    private final int capacity;
    private final LinkedHashMap<String, Object> pages = new LinkedHashMap<>(16, 0.75f, true);
    private final Counter hits;
    private final Counter misses;
    private final Counter evictions;

    public BufferPoolManager(
            MeterRegistry meterRegistry,
            @Value("${forge.storage.buffer-pool-capacity:256}") int capacity
    ) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Buffer-pool capacity must be positive.");
        }
        this.capacity = capacity;
        this.hits = Counter.builder("forge.database.buffer_pool.hits").register(meterRegistry);
        this.misses = Counter.builder("forge.database.buffer_pool.misses").register(meterRegistry);
        this.evictions = Counter.builder("forge.database.buffer_pool.evictions").register(meterRegistry);
        Gauge.builder("forge.database.buffer_pool.resident_pages", this, BufferPoolManager::size)
                .register(meterRegistry);
    }

    public <T> T getOrLoad(String pageId, Class<T> pageType, Supplier<T> loader) {
        synchronized (this) {
            Object existing = pages.get(pageId);
            if (existing != null) {
                hits.increment();
                return pageType.cast(existing);
            }
        }

        misses.increment();
        T loaded = loader.get();
        if (loaded == null) {
            return null;
        }
        synchronized (this) {
            Object concurrentValue = pages.get(pageId);
            if (concurrentValue != null) {
                return pageType.cast(concurrentValue);
            }
            cachePage(pageId, loaded);
        }
        return loaded;
    }

    public synchronized void put(String pageId, Object page) {
        cachePage(pageId, page);
    }

    public synchronized void invalidate(String pageId) {
        pages.remove(pageId);
    }

    public synchronized void clear() {
        pages.clear();
    }

    public synchronized int size() {
        return pages.size();
    }

    public synchronized BufferPoolStats stats() {
        double total = hits.count() + misses.count();
        return new BufferPoolStats(
                capacity,
                pages.size(),
                hits.count(),
                misses.count(),
                evictions.count(),
                total == 0 ? 0 : hits.count() / total);
    }

    private void cachePage(String pageId, Object page) {
        if (pages.containsKey(pageId)) {
            pages.put(pageId, page);
            return;
        }
        if (pages.size() == capacity) {
            String eldestPageId = pages.keySet().iterator().next();
            pages.remove(eldestPageId);
            evictions.increment();
        }
        pages.put(pageId, page);
    }

    public record BufferPoolStats(
            int capacity,
            int residentPages,
            double hits,
            double misses,
            double evictions,
            double hitRatio
    ) {}
}
