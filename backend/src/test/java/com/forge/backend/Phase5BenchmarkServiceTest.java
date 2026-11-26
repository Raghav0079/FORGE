package com.forge.backend;

import com.forge.backend.dto.BenchmarkRequest;
import com.forge.backend.integration.CppSchedulerClient;
import com.forge.backend.repository.TaskExecutionRepository;
import com.forge.backend.repository.TaskRepository;
import com.forge.backend.scheduler.SchedulerManager;
import com.forge.backend.scheduler.strategy.FCFSScheduler;
import com.forge.backend.scheduler.strategy.PriorityScheduler;
import com.forge.backend.scheduler.strategy.RoundRobinScheduler;
import com.forge.backend.scheduler.strategy.SJFScheduler;
import com.forge.backend.service.BenchmarkService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class Phase5BenchmarkServiceTest {

    private final BenchmarkService benchmarkService = new BenchmarkService(
            mock(TaskRepository.class),
            mock(TaskExecutionRepository.class),
            mock(CppSchedulerClient.class),
            new SchedulerManager(List.of(
                    new FCFSScheduler(),
                    new SJFScheduler(),
                    new PriorityScheduler(),
                    new RoundRobinScheduler())),
            4,
            30_000);

    @Test
    void rejectsInvalidExecutionTimeRange() {
        BenchmarkRequest invalid = new BenchmarkRequest(2, 1000, 100, 7);
        assertThatThrownBy(() -> benchmarkService.run(invalid))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsUnboundedLiveWorkloadBeforeDispatch() {
        BenchmarkRequest tooLarge = new BenchmarkRequest(100, 100, 500, 7);

        assertThatThrownBy(() -> benchmarkService.run(tooLarge))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("total work limit");
    }
}
