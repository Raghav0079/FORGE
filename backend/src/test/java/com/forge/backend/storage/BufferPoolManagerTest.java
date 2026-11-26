package com.forge.backend.storage;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BufferPoolManagerTest {

    @Test
    void cachesPagesAndEvictsLeastRecentlyUsedEntry() {
        BufferPoolManager pool = new BufferPoolManager(new SimpleMeterRegistry(), 2);
        AtomicInteger loads = new AtomicInteger();

        pool.getOrLoad("a", String.class, () -> {
            loads.incrementAndGet();
            return "page-a";
        });
        pool.getOrLoad("b", String.class, () -> "page-b");
        pool.getOrLoad("a", String.class, () -> "unused");
        pool.getOrLoad("c", String.class, () -> "page-c");
        pool.getOrLoad("b", String.class, () -> {
            loads.incrementAndGet();
            return "page-b";
        });

        assertEquals(2, loads.get());
        assertEquals(1, pool.stats().hits());
        assertEquals(4, pool.stats().misses());
        assertEquals(2, pool.stats().evictions());
        assertEquals(0.2, pool.stats().hitRatio());
    }
}
