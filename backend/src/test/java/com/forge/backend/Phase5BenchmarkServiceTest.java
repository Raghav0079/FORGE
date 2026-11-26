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
import com.forge.backend.storage.BufferPoolManager;
import com.forge.backend.storage.TaskQueryIndex;
import com.forge.backend.storage.TaskStorageEngine;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class Phase5BenchmarkServiceTest {

    private final TaskRepository taskRepository = mock(TaskRepository.class);
    private final TaskExecutionRepository taskExecutionRepository = mock(TaskExecutionRepository.class);
    private final CppSchedulerClient cppSchedulerClient = mock(CppSchedulerClient.class);
    private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
    private final BenchmarkService benchmarkService = new BenchmarkService(
            taskRepository,
            taskExecutionRepository,
            cppSchedulerClient,
            new SchedulerManager(List.of(
                    new FCFSScheduler(),
                    new SJFScheduler(),
                    new PriorityScheduler(),
                    new RoundRobinScheduler())),
            new TaskStorageEngine(
                    taskRepository,
                    new BufferPoolManager(meterRegistry, 8),
                    new TaskQueryIndex(),
                    meterRegistry),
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

    @Test
    void refusesToCreateBenchmarkTasksWhenCoreIsDisconnected() {
        assertThatThrownBy(() -> benchmarkService.run(new BenchmarkRequest(1, 1, 1, 7)))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("C++ scheduler is unavailable");
        verifyNoInteractions(taskRepository, taskExecutionRepository);
    }
}
