package com.forge.backend.security;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class TokenBucketRateLimiter {

    private final int capacity;
    private final double refillTokensPerSecond;
    private final Counter rejectionCounter;
    private final TokenBucketStore tokenBucketStore;

    public TokenBucketRateLimiter(
            RateLimitProperties properties,
            MeterRegistry meterRegistry,
            TokenBucketStore tokenBucketStore
    ) {
        this.capacity = properties.getCapacity();
        this.refillTokensPerSecond = properties.getRefillTokensPerSecond();
        this.tokenBucketStore = tokenBucketStore;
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
        return tokenBucketStore.tryConsume(key, capacity, refillTokensPerSecond);
    }

    public record RateLimitDecision(
            boolean allowed,
            long remaining,
            long retryAfterSeconds,
            int limit
    ) {}

}
