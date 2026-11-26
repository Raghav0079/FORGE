package com.forge.backend.security;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Component
public class TokenBucketRateLimiter {

    private final int capacity;
    private final double refillTokensPerSecond;
    private final Counter rejectionCounter;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public TokenBucketRateLimiter(RateLimitProperties properties, MeterRegistry meterRegistry) {
        this.capacity = properties.getCapacity();
        this.refillTokensPerSecond = properties.getRefillTokensPerSecond();
        if (capacity < 1 || !Double.isFinite(refillTokensPerSecond) || refillTokensPerSecond <= 0) {
            throw new IllegalArgumentException(
                    "Rate-limit capacity and refill rate must both be positive.");
        }
        this.rejectionCounter = Counter.builder("forge.rate_limit.rejections")
                .description("HTTP requests rejected by the token bucket rate limiter")
                .register(meterRegistry);
    }

    public void recordRejection() {
        rejectionCounter.increment();
    }

    public RateLimitDecision tryConsume(String key) {
        long now = System.nanoTime();
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(capacity, now));
        synchronized (bucket) {
            bucket.refill(now, capacity, refillTokensPerSecond);
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                return new RateLimitDecision(true, (long) bucket.tokens, 0, capacity);
            }
            long retryAfterSeconds = (long) Math.ceil(
                    (1.0 - bucket.tokens) / refillTokensPerSecond);
            return new RateLimitDecision(
                    false, (long) bucket.tokens, Math.max(1, retryAfterSeconds), capacity);
        }
    }

    public record RateLimitDecision(
            boolean allowed,
            long remaining,
            long retryAfterSeconds,
            int limit
    ) {}

    private static final class Bucket {
        private double tokens;
        private long lastRefillNanos;

        private Bucket(int capacity, long now) {
            this.tokens = capacity;
            this.lastRefillNanos = now;
        }

        private void refill(long now, int capacity, double refillTokensPerSecond) {
            long elapsedNanos = now - lastRefillNanos;
            if (elapsedNanos <= 0) {
                return;
            }
            double elapsedSeconds = (double) elapsedNanos / TimeUnit.SECONDS.toNanos(1);
            tokens = Math.min(capacity, tokens + elapsedSeconds * refillTokensPerSecond);
            lastRefillNanos = now;
        }
    }
}
