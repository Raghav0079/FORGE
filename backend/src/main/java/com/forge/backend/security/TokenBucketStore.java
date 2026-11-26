package com.forge.backend.security;

public interface TokenBucketStore {

    TokenBucketRateLimiter.RateLimitDecision tryConsume(
            String key,
            int capacity,
            double refillTokensPerSecond
    );
}
