package com.forge.backend.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@Component
@ConditionalOnProperty(name = "forge.cache.type", havingValue = "redis")
public class RedisTokenBucketStore implements TokenBucketStore {

    private static final DefaultRedisScript<String> TOKEN_BUCKET_SCRIPT =
            new DefaultRedisScript<>("""
                    local state = redis.call('HMGET', KEYS[1], 'tokens', 'updated')
                    local capacity = tonumber(ARGV[1])
                    local refillRate = tonumber(ARGV[2])
                    local now = tonumber(ARGV[3])
                    local tokens = tonumber(state[1])
                    if tokens == nil then
                      tokens = capacity
                    else
                      local elapsed = math.max(0, now - tonumber(state[2])) / 1000
                      tokens = math.min(capacity, tokens + elapsed * refillRate)
                    end
                    local allowed = 0
                    if tokens >= 1 then
                      tokens = tokens - 1
                      allowed = 1
                    end
                    local retryAfter = 0
                    if allowed == 0 then
                      retryAfter = math.max(1, math.ceil((1 - tokens) / refillRate))
                    end
                    redis.call('HSET', KEYS[1], 'tokens', tokens, 'updated', now)
                    redis.call('PEXPIRE', KEYS[1], tonumber(ARGV[4]))
                    return allowed .. ':' .. math.floor(tokens) .. ':' .. retryAfter
                    """, String.class);

    private final StringRedisTemplate redisTemplate;

    public RedisTokenBucketStore(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @Override
    public TokenBucketRateLimiter.RateLimitDecision tryConsume(
            String key,
            int capacity,
            double refillTokensPerSecond
    ) {
        String redisKey = "forge:rate-limit:" + UUID.nameUUIDFromBytes(
                key.getBytes(StandardCharsets.UTF_8));
        long ttlMillis = Math.max(1_000L, (long) Math.ceil(
                capacity / refillTokensPerSecond * 1_000) + 1_000L);
        String result = redisTemplate.execute(
                TOKEN_BUCKET_SCRIPT,
                List.of(redisKey),
                Integer.toString(capacity),
                Double.toString(refillTokensPerSecond),
                Long.toString(System.currentTimeMillis()),
                Long.toString(ttlMillis));
        if (result == null) {
            throw new IllegalStateException("Redis token-bucket script returned no result.");
        }
        String[] parts = result.split(":", -1);
        if (parts.length != 3) {
            throw new IllegalStateException("Redis token-bucket script returned an invalid result.");
        }
        return new TokenBucketRateLimiter.RateLimitDecision(
                "1".equals(parts[0]),
                Long.parseLong(parts[1]),
                Long.parseLong(parts[2]),
                capacity);
    }
}
