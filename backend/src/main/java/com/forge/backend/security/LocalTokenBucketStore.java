package com.forge.backend.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Component
@ConditionalOnProperty(name = "forge.cache.type", havingValue = "local", matchIfMissing = true)
public class LocalTokenBucketStore implements TokenBucketStore {

    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    public TokenBucketRateLimiter.RateLimitDecision tryConsume(
            String key,
            int capacity,
            double refillTokensPerSecond
    ) {
        long now = System.nanoTime();
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(capacity, now));
        synchronized (bucket) {
            bucket.refill(now, capacity, refillTokensPerSecond);
            if (bucket.tokens >= 1.0) {
                bucket.tokens -= 1.0;
                return new TokenBucketRateLimiter.RateLimitDecision(
                        true, (long) bucket.tokens, 0, capacity);
            }
            long retryAfterSeconds = (long) Math.ceil(
                    (1.0 - bucket.tokens) / refillTokensPerSecond);
            return new TokenBucketRateLimiter.RateLimitDecision(
                    false, (long) bucket.tokens, Math.max(1, retryAfterSeconds), capacity);
        }
    }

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
