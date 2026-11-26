package com.forge.backend.security;

import com.forge.backend.dto.TaskResponseDTO;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.config.CacheConfig;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RedisCacheSerializationTest {

    @Test
    void serializesTaskResponseRecordsWithTheirRuntimeType() {
        TaskResponseDTO original = new TaskResponseDTO(
                UUID.randomUUID(),
                "redis cache",
                "serializer test",
                3,
                250L,
                TaskStatus.QUEUED,
                SchedulingAlgorithm.SRTF,
                LocalDateTime.now(),
                LocalDateTime.now(),
                LocalDateTime.now());
        RedisSerializer<Object> serializer = new CacheConfig().redisCacheValueSerializer();

        Object restored = serializer.deserialize(serializer.serialize(original));

        assertEquals(original, restored);
    }
}
