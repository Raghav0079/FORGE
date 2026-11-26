package com.forge.backend.dto;

import com.forge.backend.model.SchedulingAlgorithm;

import java.util.List;

public record BenchmarkResponse(
        long seed,
        int taskCount,
        List<AlgorithmResult> results
) {

    public record AlgorithmResult(
            SchedulingAlgorithm algorithm,
            SchedulingAlgorithm selectedAdaptiveAlgorithm,
            double averageWaitingTimeMs,
            double averageTurnaroundTimeMs,
            double averageResponseTimeMs,
            double throughputTasksPerSecond,
            double workerUtilizationPercent,
            long totalExecutionTimeMs
    ) {}
}
