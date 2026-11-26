package com.forge.backend.scheduler.strategy;

import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import com.forge.backend.model.Worker;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Component
public class MultilevelFeedbackQueueScheduler implements SchedulerStrategy {

    private static final long AGING_INTERVAL_SECONDS = 1;

    @Override
    public Optional<Task> selectNextTask(List<Task> queue, Worker worker) {
        if (queue == null || queue.isEmpty()) {
            return Optional.empty();
        }
        LocalDateTime now = LocalDateTime.now();
        return queue.stream()
                .min(Comparator.comparingInt((Task task) -> effectiveLevel(task, now))
                        .thenComparing(Task::getArrivalTime));
    }

    @Override
    public SchedulingAlgorithm algorithmType() {
        return SchedulingAlgorithm.MULTILEVEL_FEEDBACK_QUEUE;
    }

    private static int effectiveLevel(Task task, LocalDateTime now) {
        int initialLevel = task.getPriority() >= 7 ? 0 : task.getPriority() >= 4 ? 1 : 2;
        LocalDateTime arrival = task.getArrivalTime() == null ? now : task.getArrivalTime();
        long waitedSeconds = Math.max(0, Duration.between(arrival, now).getSeconds());
        int promotions = (int) (waitedSeconds / AGING_INTERVAL_SECONDS);
        return Math.max(0, initialLevel - promotions);
    }
}
