package com.forge.backend.scheduler.strategy;

import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import com.forge.backend.model.Worker;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Component
public class MultilevelQueueScheduler implements SchedulerStrategy {

    @Override
    public Optional<Task> selectNextTask(List<Task> queue, Worker worker) {
        if (queue == null || queue.isEmpty()) {
            return Optional.empty();
        }
        return queue.stream()
                .min(Comparator.comparingInt(MultilevelQueueScheduler::queueLevel)
                        .thenComparing(Task::getArrivalTime));
    }

    @Override
    public SchedulingAlgorithm algorithmType() {
        return SchedulingAlgorithm.MULTILEVEL_QUEUE;
    }

    private static int queueLevel(Task task) {
        if (task.getPriority() >= 7) {
            return 0;
        }
        return task.getPriority() >= 4 ? 1 : 2;
    }
}
