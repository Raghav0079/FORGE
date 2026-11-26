package com.forge.backend;

import com.forge.backend.dto.BenchmarkRequest;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.scheduler.SchedulerManager;
import com.forge.backend.scheduler.strategy.FCFSScheduler;
import com.forge.backend.scheduler.strategy.PriorityScheduler;
import com.forge.backend.scheduler.strategy.RoundRobinScheduler;
import com.forge.backend.scheduler.strategy.SJFScheduler;
import com.forge.backend.service.BenchmarkService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class Phase5BenchmarkServiceTest {

    private final BenchmarkService benchmarkService = new BenchmarkService(new SchedulerManager(List.of(
            new FCFSScheduler(),
            new SJFScheduler(),
            new PriorityScheduler(),
            new RoundRobinScheduler()
    )));

    @Test
    void producesDeterministicComparisonsForAllPolicies() {
        BenchmarkRequest request = new BenchmarkRequest(10, 100, 1000, 1234);

        var firstRun = benchmarkService.run(request);
        var secondRun = benchmarkService.run(request);

        assertThat(firstRun).isEqualTo(secondRun);
        assertThat(firstRun.results())
                .extracting(result -> result.algorithm())
                .containsExactly(
                        SchedulingAlgorithm.FCFS,
                        SchedulingAlgorithm.SJF,
                        SchedulingAlgorithm.PRIORITY,
                        SchedulingAlgorithm.ROUND_ROBIN,
                        SchedulingAlgorithm.ADAPTIVE
                );
        assertThat(firstRun.results())
                .allSatisfy(result -> {
                    assertThat(result.averageWaitingTimeMs()).isGreaterThanOrEqualTo(0);
                    assertThat(result.averageTurnaroundTimeMs()).isPositive();
                    assertThat(result.throughputTasksPerSecond()).isPositive();
                });
    }

    @Test
    void rejectsInvalidExecutionTimeRange() {
        BenchmarkRequest invalid = new BenchmarkRequest(2, 1000, 100, 7);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> benchmarkService.run(invalid))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
