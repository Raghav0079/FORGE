package com.forge.backend.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

public record BenchmarkRequest(
        @Min(1) @Max(5000) int taskCount,
        @Min(1) @Max(60000) long minExecutionTimeMs,
        @Min(1) @Max(60000) long maxExecutionTimeMs,
        long seed
) {

    @AssertTrue(message = "Minimum execution time must not exceed maximum execution time")
    public boolean isExecutionTimeRangeValid() {
        return minExecutionTimeMs <= maxExecutionTimeMs;
    }
}
