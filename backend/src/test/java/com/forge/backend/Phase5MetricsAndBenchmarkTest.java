package com.forge.backend;

import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import com.forge.backend.model.TaskExecution;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.model.Worker;
import com.forge.backend.model.WorkerStatus;
import com.forge.backend.integration.CppSchedulerClient;
import com.forge.backend.integration.CppTaskCompletedEvent;
import com.forge.backend.repository.TaskExecutionRepository;
import com.forge.backend.repository.TaskRepository;
import com.forge.backend.repository.WorkerRepository;
import com.forge.backend.service.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class Phase5MetricsAndBenchmarkTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private TaskExecutionRepository taskExecutionRepository;

    @Autowired
    private WorkerRepository workerRepository;

    @Autowired
    private TaskService taskService;

    @MockitoBean
    private CppSchedulerClient cppSchedulerClient;

    @BeforeEach
    void clearData() {
        taskExecutionRepository.deleteAll();
        taskRepository.deleteAll();
        workerRepository.deleteAll();
    }

    @Test
    void exposesAggregatedSchedulerMetrics() throws Exception {
        Task first = taskRepository.save(task("completed-1", TaskStatus.COMPLETED));
        Task second = taskRepository.save(task("completed-2", TaskStatus.COMPLETED));
        taskRepository.save(task("queued", TaskStatus.QUEUED));

        LocalDateTime finishedAt = LocalDateTime.now().withNano(0);
        taskExecutionRepository.saveAll(List.of(
                execution(first, finishedAt.minusSeconds(1), 20, 100),
                execution(second, finishedAt, 40, 200)
        ));
        workerRepository.saveAll(List.of(
                worker("busy", WorkerStatus.BUSY),
                worker("idle", WorkerStatus.IDLE)
        ));

        mockMvc.perform(get("/api/metrics/scheduler")
                        .with(user("operator").roles("OPERATOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queueLength").value(1))
                .andExpect(jsonPath("$.completedTasks").value(2))
                .andExpect(jsonPath("$.averageWaitingTimeMs").value(30.0))
                .andExpect(jsonPath("$.averageTurnaroundTimeMs").value(150.0))
                .andExpect(jsonPath("$.busyWorkers").value(1))
                .andExpect(jsonPath("$.totalWorkers").value(2))
                .andExpect(jsonPath("$.workerUtilizationPercent").value(50.0))
                .andExpect(jsonPath("$.completedTasksPerSecond").value(2.0));
    }

    @Test
    void runsLiveBenchmarkAndAggregatesPersistedExecutionRecords() throws Exception {
        when(cppSchedulerClient.isConnected()).thenReturn(true);
        doAnswer(invocation -> {
            Task task = invocation.getArgument(0);
            long durationMs = Math.max(1, task.getExecutionTime());
            long waitingTimeMs = task.getPriority();
            LocalDateTime finishedAt = LocalDateTime.now().withNano(0);
            taskService.completeTaskFromCpp(new CppTaskCompletedEvent(
                    task.getId(),
                    finishedAt.minusNanos(durationMs * 1_000_000L),
                    finishedAt,
                    durationMs,
                    waitingTimeMs,
                    waitingTimeMs + durationMs));
            return null;
        }).when(cppSchedulerClient).submitBenchmarkTask(any(Task.class));

        mockMvc.perform(post("/api/benchmarks/run")
                        .with(user("operator").roles("OPERATOR"))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"taskCount":8,"minExecutionTimeMs":10,
                                 "maxExecutionTimeMs":100,"seed":44}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskCount").value(8))
                .andExpect(jsonPath("$.results.length()").value(5))
                .andExpect(jsonPath("$.results[0].averageResponseTimeMs").isNumber())
                .andExpect(jsonPath("$.results[0].throughputTasksPerSecond").isNumber())
                .andExpect(jsonPath("$.results[0].workerUtilizationPercent").isNumber())
                .andExpect(jsonPath("$.results[0].totalExecutionTimeMs").isNumber())
                .andExpect(jsonPath("$.results[4].algorithm").value("ADAPTIVE"))
                .andExpect(jsonPath("$.results[4].selectedAdaptiveAlgorithm").value("ROUND_ROBIN"));
        assertThat(taskExecutionRepository.count()).isEqualTo(40);
        verify(cppSchedulerClient, times(40)).submitBenchmarkTask(any(Task.class));
    }

    private Task task(String name, TaskStatus status) {
        return Task.builder()
                .name(name)
                .priority(5)
                .status(status)
                .schedulingAlgorithm(SchedulingAlgorithm.FCFS)
                .executionTime(80L)
                .build();
    }

    private TaskExecution execution(
            Task task,
            LocalDateTime finishedAt,
            long waitingTime,
            long turnaroundTime
    ) {
        return TaskExecution.builder()
                .task(task)
                .status(TaskStatus.COMPLETED)
                .startedAt(finishedAt.minusNanos((turnaroundTime - waitingTime) * 1_000_000L))
                .finishedAt(finishedAt)
                .durationMs(turnaroundTime - waitingTime)
                .waitingTimeMs(waitingTime)
                .turnaroundTimeMs(turnaroundTime)
                .build();
    }

    private Worker worker(String name, WorkerStatus status) {
        return Worker.builder().name(name).status(status).build();
    }
}
