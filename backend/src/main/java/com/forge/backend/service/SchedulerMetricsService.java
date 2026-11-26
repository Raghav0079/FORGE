package com.forge.backend.service;

import com.forge.backend.model.TaskStatus;
import com.forge.backend.model.WorkerStatus;
import com.forge.backend.repository.TaskExecutionRepository;
import com.forge.backend.repository.TaskRepository;
import com.forge.backend.repository.WorkerRepository;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

@Service
@RequiredArgsConstructor
public class SchedulerMetricsService {

    private final TaskRepository taskRepository;
    private final TaskExecutionRepository taskExecutionRepository;
    private final WorkerRepository workerRepository;
    private final MeterRegistry meterRegistry;
    private final AtomicReference<SchedulerMetricsSnapshot> current =
            new AtomicReference<>(SchedulerMetricsSnapshot.empty());

    @jakarta.annotation.PostConstruct
    void registerGauges() {
        Gauge.builder("forge.scheduler.queue.length", current, value -> value.get().queueLength())
                .register(meterRegistry);
        Gauge.builder("forge.scheduler.tasks.completed", current, value -> value.get().completedTasks())
                .register(meterRegistry);
        Gauge.builder("forge.scheduler.tasks.per.second", current,
                        value -> value.get().completedTasksPerSecond())
                .register(meterRegistry);
        Gauge.builder("forge.scheduler.waiting.time.average", current,
                        value -> value.get().averageWaitingTimeMs())
                .baseUnit("milliseconds")
                .register(meterRegistry);
        Gauge.builder("forge.scheduler.turnaround.time.average", current,
                        value -> value.get().averageTurnaroundTimeMs())
                .baseUnit("milliseconds")
                .register(meterRegistry);
        Gauge.builder("forge.scheduler.worker.utilization", current,
                        value -> value.get().workerUtilizationPercent())
                .baseUnit("percent")
                .register(meterRegistry);
    }

    @Transactional(readOnly = true)
    public SchedulerMetricsSnapshot getSchedulerMetrics() {
        SchedulerMetricsSnapshot snapshot = collectSnapshot();
        current.set(snapshot);
        return snapshot;
    }

    @Scheduled(fixedDelayString = "${forge.metrics.refresh-interval-ms:5000}")
    @Transactional(readOnly = true)
    public void refreshMetrics() {
        current.set(collectSnapshot());
    }

    private SchedulerMetricsSnapshot collectSnapshot() {
        var aggregate = taskExecutionRepository.aggregateByStatus(TaskStatus.COMPLETED);
        long completedTasks = aggregate.getCompletedTasks() == null ? 0 : aggregate.getCompletedTasks();
        double averageWaitingTimeMs = valueOrZero(aggregate.getAverageWaitingTimeMs());
        double averageTurnaroundTimeMs = valueOrZero(aggregate.getAverageTurnaroundTimeMs());
        double completedTasksPerSecond = throughput(
                completedTasks, aggregate.getFirstFinishedAt(), aggregate.getLastFinishedAt());
        long totalWorkers = workerRepository.count();
        long busyWorkers = workerRepository.countByStatus(WorkerStatus.BUSY);
        double utilization = totalWorkers == 0 ? 0.0 : (double) busyWorkers / totalWorkers * 100.0;

        return new SchedulerMetricsSnapshot(
                taskRepository.countByStatus(TaskStatus.QUEUED),
                completedTasks,
                completedTasksPerSecond,
                averageWaitingTimeMs,
                averageTurnaroundTimeMs,
                busyWorkers,
                totalWorkers,
                utilization
        );
    }

    private static double valueOrZero(Double value) {
        return value == null ? 0.0 : value;
    }

    private static double throughput(
            long completedTasks,
            java.time.LocalDateTime firstFinishedAt,
            java.time.LocalDateTime lastFinishedAt
    ) {
        if (completedTasks < 2 || firstFinishedAt == null || lastFinishedAt == null) {
            return 0.0;
        }
        long elapsedMillis = Duration.between(firstFinishedAt, lastFinishedAt).toMillis();
        return elapsedMillis <= 0 ? 0.0 : completedTasks * 1000.0 / elapsedMillis;
    }

    public record SchedulerMetricsSnapshot(
            long queueLength,
            long completedTasks,
            double completedTasksPerSecond,
            double averageWaitingTimeMs,
            double averageTurnaroundTimeMs,
            long busyWorkers,
            long totalWorkers,
            double workerUtilizationPercent
    ) {
        private static SchedulerMetricsSnapshot empty() {
            return new SchedulerMetricsSnapshot(0, 0, 0, 0, 0, 0, 0, 0);
        }
    }
}
