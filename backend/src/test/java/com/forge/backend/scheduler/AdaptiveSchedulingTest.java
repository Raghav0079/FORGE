package com.forge.backend.scheduler;

import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import com.forge.backend.scheduler.strategy.FCFSScheduler;
import com.forge.backend.scheduler.strategy.PriorityScheduler;
import com.forge.backend.scheduler.strategy.RoundRobinScheduler;
import com.forge.backend.scheduler.strategy.SJFScheduler;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptiveSchedulingTest {

    private final SchedulerManager scheduler = new SchedulerManager(List.of(
            new FCFSScheduler(),
            new SJFScheduler(),
            new PriorityScheduler(),
            new RoundRobinScheduler()
    ));

    @Test
    void selectsRoundRobinForLargeQueues() {
        List<Task> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            tasks.add(task(i, 5, 100));
        }
        assertThat(scheduler.chooseAdaptiveAlgorithm(tasks))
                .isEqualTo(SchedulingAlgorithm.ROUND_ROBIN);
    }

    @Test
    void selectsShortestJobWhenBurstTimesVaryWidely() {
        assertThat(scheduler.chooseAdaptiveAlgorithm(List.of(
                task(0, 5, 100),
                task(1, 5, 400)
        ))).isEqualTo(SchedulingAlgorithm.SJF);
    }

    @Test
    void selectsSrtfForExtremeBurstTimeRatios() {
        assertThat(scheduler.chooseAdaptiveAlgorithm(List.of(
                task(0, 5, 100),
                task(1, 5, 800)
        ))).isEqualTo(SchedulingAlgorithm.SRTF);
    }

    @Test
    void selectsMultilevelQueueForMediumPrioritySpreadAndQueueDepth() {
        assertThat(scheduler.chooseAdaptiveAlgorithm(List.of(
                task(0, 1, 100),
                task(1, 5, 100),
                task(2, 9, 100)
        ))).isEqualTo(SchedulingAlgorithm.MULTILEVEL_QUEUE);
    }

    @Test
    void selectsFeedbackQueueForLargePriorityDiverseWorkloads() {
        assertThat(scheduler.chooseAdaptiveAlgorithm(List.of(
                task(0, 1, 100),
                task(1, 3, 100),
                task(2, 5, 100),
                task(3, 7, 100),
                task(4, 9, 100)
        ))).isEqualTo(SchedulingAlgorithm.MULTILEVEL_FEEDBACK_QUEUE);
    }

    @Test
    void selectsPriorityWhenPrioritySpreadIsHigh() {
        assertThat(scheduler.chooseAdaptiveAlgorithm(List.of(
                task(0, 1, 100),
                task(1, 8, 100)
        ))).isEqualTo(SchedulingAlgorithm.PRIORITY);
    }

    @Test
    void defaultsToFirstComeFirstServedForSimilarTasks() {
        assertThat(scheduler.chooseAdaptiveAlgorithm(List.of(
                task(0, 5, 100),
                task(1, 6, 200)
        ))).isEqualTo(SchedulingAlgorithm.FCFS);
    }

    private Task task(int id, int priority, long executionTime) {
        return Task.builder()
                .id(new java.util.UUID(0, id + 1L))
                .name("task-" + id)
                .priority(priority)
                .executionTime(executionTime)
                .build();
    }
}
