package com.forge.backend.service.impl;

import com.forge.backend.integration.CppSchedulerClient;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import com.forge.backend.model.TaskExecution;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.model.Worker;
import com.forge.backend.model.WorkerStatus;
import com.forge.backend.repository.TaskExecutionRepository;
import com.forge.backend.repository.TaskRepository;
import com.forge.backend.repository.WorkerRepository;
import com.forge.backend.storage.TaskStorageEngine;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkerFaultRecoveryTest {

    @Test
    void marksStaleWorkerOfflineAndRequeuesOnlyItsRunningTasks() {
        UUID workerId = UUID.randomUUID();
        Worker worker = Worker.builder()
                .id(workerId)
                .name("stale-worker")
                .status(WorkerStatus.BUSY)
                .lastHeartbeatAt(LocalDateTime.now().minusMinutes(10))
                .build();
        Task task = Task.builder()
                .id(UUID.randomUUID())
                .name("orphaned")
                .priority(5)
                .executionTime(100L)
                .schedulingAlgorithm(SchedulingAlgorithm.FCFS)
                .status(TaskStatus.RUNNING)
                .build();
        TaskExecution execution = TaskExecution.builder()
                .task(task)
                .workerId(workerId)
                .startedAt(LocalDateTime.now().minusSeconds(1))
                .waitingTimeMs(20L)
                .status(TaskStatus.RUNNING)
                .build();

        WorkerRepository workers = mock(WorkerRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        TaskExecutionRepository executions = mock(TaskExecutionRepository.class);
        CppSchedulerClient schedulerClient = mock(CppSchedulerClient.class);
        when(workers.findAll()).thenReturn(List.of(worker));
        when(executions.findByWorkerIdAndStatus(workerId, TaskStatus.RUNNING))
                .thenReturn(List.of(execution));
        when(tasks.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(executions.save(any(TaskExecution.class))).thenAnswer(invocation -> invocation.getArgument(0));

        WorkerServiceImpl service = service(workers, tasks, executions, schedulerClient);
        service.checkAndMarkOfflineWorkers();

        assertThat(worker.getStatus()).isEqualTo(WorkerStatus.OFFLINE);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.QUEUED);
        assertThat(execution.getStatus()).isEqualTo(TaskStatus.FAILED);
        assertThat(execution.getFinishedAt()).isNotNull();
        assertThat(execution.getErrorMessage()).contains("heartbeat timed out");
        verify(schedulerClient).submit(task);
    }

    @Test
    void doesNotInspectOrRequeueTasksWhenWorkersAreHealthy() {
        Worker healthy = Worker.builder()
                .id(UUID.randomUUID())
                .name("healthy-worker")
                .status(WorkerStatus.IDLE)
                .lastHeartbeatAt(LocalDateTime.now())
                .build();
        WorkerRepository workers = mock(WorkerRepository.class);
        TaskExecutionRepository executions = mock(TaskExecutionRepository.class);
        when(workers.findAll()).thenReturn(List.of(healthy));

        service(
                workers,
                mock(TaskRepository.class),
                executions,
                mock(CppSchedulerClient.class)).checkAndMarkOfflineWorkers();

        verify(executions, org.mockito.Mockito.never())
                .findByWorkerIdAndStatus(any(), any());
    }

    private static WorkerServiceImpl service(
            WorkerRepository workers,
            TaskRepository tasks,
            TaskExecutionRepository executions,
            CppSchedulerClient schedulerClient
    ) {
        WorkerServiceImpl service = new WorkerServiceImpl(
                workers, tasks, executions, schedulerClient, mock(TaskStorageEngine.class));
        ReflectionTestUtils.setField(service, "heartbeatTimeoutSeconds", 120L);
        return service;
    }
}
