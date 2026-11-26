package com.forge.backend.storage;

import com.forge.backend.dto.TaskExecutionResponseDTO;
import com.forge.backend.dto.TaskResponseDTO;
import com.forge.backend.model.Task;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.repository.TaskRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

@Component
public class TaskStorageEngine {

    private final TaskRepository taskRepository;
    private final BufferPoolManager bufferPool;
    private final TaskQueryIndex queryIndex;
    private final Counter queryCount;
    private final Counter queryFailures;
    private final Timer queryLatency;
    private volatile boolean indexInitialized;

    public TaskStorageEngine(
            TaskRepository taskRepository,
            BufferPoolManager bufferPool,
            TaskQueryIndex queryIndex,
            MeterRegistry meterRegistry
    ) {
        this.taskRepository = taskRepository;
        this.bufferPool = bufferPool;
        this.queryIndex = queryIndex;
        this.queryCount = Counter.builder("forge.database.queries")
                .description("Database queries executed by the custom task storage layer")
                .register(meterRegistry);
        this.queryFailures = Counter.builder("forge.database.query.failures")
                .description("Failed queries executed by the custom task storage layer")
                .register(meterRegistry);
        this.queryLatency = Timer.builder("forge.database.query.latency")
                .description("Custom storage query latency")
                .register(meterRegistry);
    }

    public TaskResponseDTO readTask(UUID taskId, Supplier<TaskResponseDTO> loader) {
        ensureIndexInitialized();
        return bufferPool.getOrLoad(taskPageId(taskId), TaskResponseDTO.class, () -> {
            TaskResponseDTO task = executeQuery(loader);
            queryIndex.upsert(task);
            return task;
        });
    }

    public List<TaskExecutionResponseDTO> readExecutionHistory(
            UUID taskId,
            Supplier<List<TaskExecutionResponseDTO>> loader
    ) {
        ExecutionPage page = bufferPool.getOrLoad(
                executionPageId(taskId),
                ExecutionPage.class,
                () -> new ExecutionPage(executeQuery(loader)));
        return page.executions();
    }

    public List<TaskResponseDTO> findByStatus(TaskStatus status) {
        ensureIndexInitialized();
        return queryIndex.findByStatus(status);
    }

    public List<TaskResponseDTO> findByPriorityRange(int minimum, int maximum) {
        ensureIndexInitialized();
        return queryIndex.findByPriorityRange(minimum, maximum);
    }

    public void indexTask(Task task) {
        ensureIndexInitialized();
        TaskResponseDTO snapshot = toResponse(task);
        Runnable applyUpdate = () -> {
            queryIndex.upsert(snapshot);
            bufferPool.put(taskPageId(task.getId()), snapshot);
            bufferPool.invalidate(executionPageId(task.getId()));
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    applyUpdate.run();
                }
            });
        } else {
            applyUpdate.run();
        }
    }

    public void indexTasks(List<Task> tasks) {
        tasks.forEach(this::indexTask);
    }

    public BufferPoolManager.BufferPoolStats bufferPoolStats() {
        return bufferPool.stats();
    }

    public int indexedTaskCount() {
        ensureIndexInitialized();
        return queryIndex.size();
    }

    public synchronized void rebuildIndex() {
        queryIndex.clear();
        bufferPool.clear();
        indexInitialized = false;
        ensureIndexInitialized();
    }

    public DatabaseQueryStats queryStats() {
        return new DatabaseQueryStats(
                queryCount.count(),
                queryFailures.count(),
                queryLatency.mean(java.util.concurrent.TimeUnit.MILLISECONDS),
                queryLatency.max(java.util.concurrent.TimeUnit.MILLISECONDS));
    }

    private synchronized void ensureIndexInitialized() {
        if (indexInitialized) {
            return;
        }
        List<Task> existingTasks = executeQuery(taskRepository::findAll);
        existingTasks.forEach(task -> queryIndex.upsert(toResponse(task)));
        indexInitialized = true;
    }

    private <T> T executeQuery(Supplier<T> query) {
        Timer.Sample sample = Timer.start();
        queryCount.increment();
        try {
            return query.get();
        } catch (RuntimeException exception) {
            queryFailures.increment();
            throw exception;
        } finally {
            sample.stop(queryLatency);
        }
    }

    private static TaskResponseDTO toResponse(Task task) {
        return new TaskResponseDTO(
                task.getId(),
                task.getName(),
                task.getDescription(),
                task.getPriority(),
                task.getExecutionTime(),
                task.getStatus(),
                task.getSchedulingAlgorithm(),
                task.getArrivalTime(),
                task.getCreatedAt(),
                task.getUpdatedAt());
    }

    private static String taskPageId(UUID id) {
        return "tasks/" + id;
    }

    private static String executionPageId(UUID id) {
        return "executions/" + id;
    }

    private record ExecutionPage(List<TaskExecutionResponseDTO> executions) {
        private ExecutionPage {
            executions = List.copyOf(executions);
        }
    }

    public record DatabaseQueryStats(
            double queryCount,
            double queryFailures,
            double averageLatencyMs,
            double maxLatencyMs
    ) {}
}
