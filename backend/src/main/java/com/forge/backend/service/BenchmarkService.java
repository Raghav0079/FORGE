package com.forge.backend.service;

import com.forge.backend.dto.BenchmarkRequest;
import com.forge.backend.dto.BenchmarkResponse;
import com.forge.backend.dto.BenchmarkResponse.AlgorithmResult;
import com.forge.backend.integration.CppSchedulerClient;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import com.forge.backend.model.TaskExecution;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.repository.TaskExecutionRepository;
import com.forge.backend.repository.TaskRepository;
import com.forge.backend.scheduler.SchedulerManager;
import com.forge.backend.storage.TaskStorageEngine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

@Service
public class BenchmarkService {

    private static final long POLL_INTERVAL_MS = 25;
    private static final long TIMEOUT_GRACE_MS = 5_000;
    private static final List<SchedulingAlgorithm> BENCHMARK_ALGORITHMS = List.of(
            SchedulingAlgorithm.FCFS,
            SchedulingAlgorithm.SJF,
            SchedulingAlgorithm.PRIORITY,
            SchedulingAlgorithm.ROUND_ROBIN,
            SchedulingAlgorithm.SRTF,
            SchedulingAlgorithm.MULTILEVEL_QUEUE,
            SchedulingAlgorithm.MULTILEVEL_FEEDBACK_QUEUE,
            SchedulingAlgorithm.ADAPTIVE
    );

    private final TaskRepository taskRepository;
    private final TaskExecutionRepository taskExecutionRepository;
    private final CppSchedulerClient cppSchedulerClient;
    private final SchedulerManager schedulerManager;
    private final TaskStorageEngine taskStorageEngine;
    private final int cppWorkerCount;
    private final long maxTotalWorkMs;

    public BenchmarkService(
            TaskRepository taskRepository,
            TaskExecutionRepository taskExecutionRepository,
            CppSchedulerClient cppSchedulerClient,
            SchedulerManager schedulerManager,
            TaskStorageEngine taskStorageEngine,
            @Value("${forge.cpp.worker-count:4}") int cppWorkerCount,
            @Value("${forge.benchmark.max-total-work-ms:30000}") long maxTotalWorkMs
    ) {
        if (cppWorkerCount < 1 || maxTotalWorkMs < 1) {
            throw new IllegalArgumentException("Benchmark worker count and work limit must be positive.");
        }
        this.taskRepository = taskRepository;
        this.taskExecutionRepository = taskExecutionRepository;
        this.cppSchedulerClient = cppSchedulerClient;
        this.schedulerManager = schedulerManager;
        this.taskStorageEngine = taskStorageEngine;
        this.cppWorkerCount = cppWorkerCount;
        this.maxTotalWorkMs = maxTotalWorkMs;
    }

    public BenchmarkResponse run(BenchmarkRequest request) {
        if (!request.isExecutionTimeRangeValid()) {
            throw new IllegalArgumentException(
                    "Minimum execution time must not exceed maximum execution time.");
        }
        validateWorkLimit(request);
        ensureSchedulerConnected();
        List<WorkloadTask> workload = createWorkload(request);
        SchedulingAlgorithm adaptiveChoice = schedulerManager.chooseAdaptiveAlgorithm(
                workload.stream().map(WorkloadTask::toTask).toList());

        long deadlineNanos = System.nanoTime()
                + TimeUnit.MILLISECONDS.toNanos(maxTotalWorkMs + TIMEOUT_GRACE_MS);
        List<AlgorithmResult> results = new ArrayList<>(BENCHMARK_ALGORITHMS.size());
        for (SchedulingAlgorithm algorithm : BENCHMARK_ALGORITHMS) {
            SchedulingAlgorithm selectedAdaptiveAlgorithm =
                    algorithm == SchedulingAlgorithm.ADAPTIVE ? adaptiveChoice : null;
            SchedulingAlgorithm taskAlgorithm =
                    selectedAdaptiveAlgorithm == null ? algorithm : SchedulingAlgorithm.ADAPTIVE;
            List<Task> savedTasks = taskRepository.saveAll(createTasks(workload, taskAlgorithm));
            taskStorageEngine.indexTasks(savedTasks);
            submitBatch(savedTasks);
            List<TaskExecution> executions = awaitExecutions(savedTasks, deadlineNanos);
            results.add(aggregate(
                    algorithm, selectedAdaptiveAlgorithm, executions));
        }
        return new BenchmarkResponse(request.seed(), request.taskCount(), results);
    }

    private void ensureSchedulerConnected() {
        if (!cppSchedulerClient.isConnected()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The C++ scheduler is unavailable for live benchmarks.");
        }
    }

    private void validateWorkLimit(BenchmarkRequest request) {
        long maximumWorkMs;
        try {
            maximumWorkMs = Math.multiplyExact(
                    Math.multiplyExact((long) request.taskCount(), request.maxExecutionTimeMs()),
                    BENCHMARK_ALGORITHMS.size());
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Requested benchmark workload is too large.", exception);
        }
        if (maximumWorkMs > maxTotalWorkMs) {
            throw new IllegalArgumentException(
                    "Requested benchmark exceeds the configured total work limit of "
                            + maxTotalWorkMs + "ms.");
        }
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

    private List<Task> createTasks(
            List<WorkloadTask> workload,
            SchedulingAlgorithm algorithm
    ) {
        String batchId = UUID.randomUUID().toString();
        List<Task> tasks = new ArrayList<>(workload.size());
        for (WorkloadTask task : workload) {
            tasks.add(Task.builder()
                    .name("benchmark-" + batchId + "-" + task.id())
                    .priority(task.priority())
                    .executionTime(task.executionTimeMs())
                    .schedulingAlgorithm(algorithm)
                    .status(TaskStatus.QUEUED)
                    .build());
        }
        return tasks;
    }

    private void submitBatch(List<Task> tasks) {
        try {
            for (Task task : tasks) {
                cppSchedulerClient.submitBenchmarkTask(task);
            }
        } catch (IllegalStateException exception) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "The C++ scheduler is unavailable for live benchmarks.",
                    exception);
        }
    }

    private List<TaskExecution> awaitExecutions(List<Task> tasks, long deadlineNanos) {
        List<UUID> taskIds = tasks.stream().map(Task::getId).toList();
        while (true) {
            List<TaskExecution> executions =
                    taskExecutionRepository.findByTaskIdInAndStatus(taskIds, TaskStatus.COMPLETED);
            if (executions.size() == taskIds.size()) {
                return executions;
            }
            if (System.nanoTime() >= deadlineNanos) {
                throw new ResponseStatusException(
                        HttpStatus.GATEWAY_TIMEOUT,
                        "Timed out waiting for the C++ scheduler to complete a benchmark batch.");
            }
            try {
                Thread.sleep(POLL_INTERVAL_MS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new ResponseStatusException(
                        HttpStatus.SERVICE_UNAVAILABLE,
                        "Interrupted while waiting for benchmark execution.",
                        exception);
            }
        }
    }

    private AlgorithmResult aggregate(
            SchedulingAlgorithm algorithm,
            SchedulingAlgorithm selectedAdaptiveAlgorithm,
            List<TaskExecution> executions
    ) {
        double averageWaitingTimeMs = executions.stream()
                .mapToLong(execution -> valueOrZero(execution.getWaitingTimeMs()))
                .average()
                .orElse(0.0);
        double averageTurnaroundTimeMs = executions.stream()
                .mapToLong(execution -> valueOrZero(execution.getTurnaroundTimeMs()))
                .average()
                .orElse(0.0);
        long totalExecutionTimeMs = executions.stream()
                .mapToLong(execution -> valueOrZero(execution.getDurationMs()))
                .sum();
        LocalDateTime firstStart = executions.stream()
                .map(TaskExecution::getStartedAt)
                .filter(time -> time != null)
                .min(LocalDateTime::compareTo)
                .orElse(null);
        LocalDateTime lastFinish = executions.stream()
                .map(TaskExecution::getFinishedAt)
                .filter(time -> time != null)
                .max(LocalDateTime::compareTo)
                .orElse(null);
        long elapsedMs = firstStart == null || lastFinish == null
                ? 0
                : Duration.between(firstStart, lastFinish).toMillis();
        double throughput = elapsedMs <= 0
                ? 0.0
                : executions.size() * 1000.0 / elapsedMs;
        double utilization = elapsedMs <= 0
                ? 0.0
                : Math.min(100.0,
                        totalExecutionTimeMs * 100.0 / (elapsedMs * cppWorkerCount));

        return new AlgorithmResult(
                algorithm,
                selectedAdaptiveAlgorithm,
                averageWaitingTimeMs,
                averageTurnaroundTimeMs,
                averageWaitingTimeMs,
                throughput,
                utilization,
                totalExecutionTimeMs);
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0 : value;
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
