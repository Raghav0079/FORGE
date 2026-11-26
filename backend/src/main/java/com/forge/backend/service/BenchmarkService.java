package com.forge.backend.service;

import com.forge.backend.dto.BenchmarkRequest;
import com.forge.backend.dto.BenchmarkResponse;
import com.forge.backend.dto.BenchmarkResponse.AlgorithmResult;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import com.forge.backend.scheduler.SchedulerManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

@Service
@RequiredArgsConstructor
public class BenchmarkService {

    private static final long ROUND_ROBIN_QUANTUM_MS = 500;
    private static final List<SchedulingAlgorithm> BENCHMARK_ALGORITHMS = List.of(
            SchedulingAlgorithm.FCFS,
            SchedulingAlgorithm.SJF,
            SchedulingAlgorithm.PRIORITY,
            SchedulingAlgorithm.ROUND_ROBIN,
            SchedulingAlgorithm.ADAPTIVE
    );

    private final SchedulerManager schedulerManager;

    public BenchmarkResponse run(BenchmarkRequest request) {
        if (!request.isExecutionTimeRangeValid()) {
            throw new IllegalArgumentException(
                    "Minimum execution time must not exceed maximum execution time.");
        }
        List<WorkloadTask> workload = createWorkload(request);
        SchedulingAlgorithm adaptiveChoice = schedulerManager.chooseAdaptiveAlgorithm(
                workload.stream().map(WorkloadTask::toTask).toList());

        List<AlgorithmResult> results = BENCHMARK_ALGORITHMS.stream()
                .map(algorithm -> simulate(
                        algorithm,
                        algorithm == SchedulingAlgorithm.ADAPTIVE ? adaptiveChoice : null,
                        workload,
                        request.taskCount()))
                .toList();
        return new BenchmarkResponse(request.seed(), request.taskCount(), results);
    }

    private List<WorkloadTask> createWorkload(BenchmarkRequest request) {
        Random random = new Random(request.seed());
        long range = request.maxExecutionTimeMs() - request.minExecutionTimeMs() + 1;
        List<WorkloadTask> workload = new ArrayList<>(request.taskCount());
        for (int i = 0; i < request.taskCount(); i++) {
            long executionTime = request.minExecutionTimeMs()
                    + (range == 1 ? 0 : random.nextLong(range));
            workload.add(new WorkloadTask(i, random.nextInt(10) + 1, executionTime));
        }
        return workload;
    }

    private AlgorithmResult simulate(
            SchedulingAlgorithm algorithm,
            SchedulingAlgorithm adaptiveChoice,
            List<WorkloadTask> workload,
            int taskCount
    ) {
        SchedulingAlgorithm effectiveAlgorithm = adaptiveChoice == null ? algorithm : adaptiveChoice;
        long[] completionTimes = effectiveAlgorithm == SchedulingAlgorithm.ROUND_ROBIN
                ? simulateRoundRobin(workload)
                : simulateNonPreemptive(effectiveAlgorithm, workload);

        long totalExecutionTimeMs = 0;
        double totalWaitingTimeMs = 0;
        double totalTurnaroundTimeMs = 0;
        for (WorkloadTask task : workload) {
            long completionTime = completionTimes[task.id()];
            totalExecutionTimeMs += task.executionTimeMs();
            totalWaitingTimeMs += completionTime - task.executionTimeMs();
            totalTurnaroundTimeMs += completionTime;
        }
        double throughput = taskCount * 1000.0 / totalExecutionTimeMs;
        return new AlgorithmResult(
                algorithm,
                adaptiveChoice,
                totalWaitingTimeMs / taskCount,
                totalTurnaroundTimeMs / taskCount,
                throughput,
                totalExecutionTimeMs
        );
    }

    private long[] simulateNonPreemptive(
            SchedulingAlgorithm algorithm,
            List<WorkloadTask> workload
    ) {
        List<WorkloadTask> ordered = new ArrayList<>(workload);
        if (algorithm == SchedulingAlgorithm.SJF) {
            ordered.sort(Comparator.comparingLong(WorkloadTask::executionTimeMs)
                    .thenComparingInt(WorkloadTask::id));
        } else if (algorithm == SchedulingAlgorithm.PRIORITY) {
            ordered.sort(Comparator.comparingInt(WorkloadTask::priority).reversed()
                    .thenComparingInt(WorkloadTask::id));
        } else if (!EnumSet.of(SchedulingAlgorithm.FCFS).contains(algorithm)) {
            throw new IllegalArgumentException("Unsupported benchmark policy: " + algorithm);
        }

        long[] completionTimes = new long[workload.size()];
        long elapsed = 0;
        for (WorkloadTask task : ordered) {
            elapsed += task.executionTimeMs();
            completionTimes[task.id()] = elapsed;
        }
        return completionTimes;
    }

    private long[] simulateRoundRobin(List<WorkloadTask> workload) {
        long[] remaining = new long[workload.size()];
        long[] completionTimes = new long[workload.size()];
        ArrayDeque<WorkloadTask> ready = new ArrayDeque<>();
        for (WorkloadTask task : workload) {
            remaining[task.id()] = task.executionTimeMs();
            ready.addLast(task);
        }

        long elapsed = 0;
        while (!ready.isEmpty()) {
            WorkloadTask task = ready.removeFirst();
            long slice = Math.min(remaining[task.id()], ROUND_ROBIN_QUANTUM_MS);
            elapsed += slice;
            remaining[task.id()] -= slice;
            if (remaining[task.id()] == 0) {
                completionTimes[task.id()] = elapsed;
            } else {
                ready.addLast(task);
            }
        }
        return completionTimes;
    }

    private record WorkloadTask(int id, int priority, long executionTimeMs) {
        private Task toTask() {
            return Task.builder()
                    .priority(priority)
                    .executionTime(executionTimeMs)
                    .build();
        }
    }
}
