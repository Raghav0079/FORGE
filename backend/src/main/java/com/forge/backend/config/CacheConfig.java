package com.forge.backend.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;

import java.time.Duration;

@Configuration
@EnableCaching
public class CacheConfig {

    @Bean
    @ConditionalOnProperty(name = "forge.cache.type", havingValue = "local", matchIfMissing = true)
    public CacheManager cacheManager() {
        return new ConcurrentMapCacheManager("tasks", "workers", "scheduler-metrics");
    }

    @Bean
    @ConditionalOnProperty(name = "forge.cache.type", havingValue = "redis")
    public RedisSerializer<Object> redisCacheValueSerializer() {
        BasicPolymorphicTypeValidator validator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("com.forge.backend.")
                .allowIfSubType("java.lang.")
                .allowIfSubType("java.time.")
                .allowIfSubType("java.util.")
                .build();
        return GenericJacksonJsonRedisSerializer.builder()
                .enableDefaultTyping(validator)
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "forge.cache.type", havingValue = "redis")
    public CacheManager redisCacheManager(
            RedisConnectionFactory connectionFactory,
            RedisSerializer<Object> redisCacheValueSerializer
    ) {
        RedisCacheConfiguration defaults = RedisCacheConfiguration.defaultCacheConfig()
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(
                        redisCacheValueSerializer))
                .entryTtl(Duration.ofMinutes(10));
        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(defaults)
                .withCacheConfiguration("tasks", defaults.entryTtl(Duration.ofMinutes(10)))
                .withCacheConfiguration("workers", defaults.entryTtl(Duration.ofMinutes(1)))
                .withCacheConfiguration("scheduler-metrics", defaults.entryTtl(Duration.ofSeconds(15)))
                .build();
    }
}
