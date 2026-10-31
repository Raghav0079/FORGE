package com.forge.backend.integration;

import java.time.LocalDateTime;
import java.util.UUID;

public record CppTaskCompletedEvent(
        UUID taskId,
        LocalDateTime startTime,
        LocalDateTime endTime,
        Long durationMs,
        Long waitingTimeMs,
        Long turnaroundTimeMs) {
}
