package com.forge.backend.storage;

import com.forge.backend.dto.TaskResponseDTO;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.model.Task;
import com.forge.backend.repository.TaskRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TaskQueryIndexTest {

    @Test
    void maintainsStatusHashAndPriorityTreeIndexesOnUpdates() {
        TaskQueryIndex index = new TaskQueryIndex();
        TaskResponseDTO task = task(5, TaskStatus.CREATED);
        index.upsert(task);
        index.upsert(task(2, TaskStatus.QUEUED, task.id()));

        assertEquals(1, index.size());
        assertEquals(0, index.findByStatus(TaskStatus.CREATED).size());
        assertEquals(task.id(), index.findByStatus(TaskStatus.QUEUED).get(0).id());
        assertEquals(task.id(), index.findByPriorityRange(1, 3).get(0).id());
        assertEquals(0, index.findByPriorityRange(4, 8).size());
    }

    @Test
    void appliesTaskIndexChangesOnlyAfterTransactionCommit() {
        TaskRepository repository = mock(TaskRepository.class);
        when(repository.findAll()).thenReturn(java.util.List.of());
        var meterRegistry = new SimpleMeterRegistry();
        var index = new TaskQueryIndex();
        var storage = new TaskStorageEngine(
                repository,
                new BufferPoolManager(meterRegistry, 4),
                index,
                meterRegistry);
        Task task = Task.builder()
                .id(UUID.randomUUID())
                .name("transactional task")
                .priority(3)
                .executionTime(100L)
                .status(TaskStatus.CREATED)
                .schedulingAlgorithm(SchedulingAlgorithm.FCFS)
                .build();

        TransactionSynchronizationManager.initSynchronization();
        try {
            storage.indexTask(task);
            assertEquals(0, index.size());
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(TransactionSynchronization::afterCommit);
            assertEquals(1, index.size());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private TaskResponseDTO task(int priority, TaskStatus status) {
        return task(priority, status, UUID.randomUUID());
    }

    private TaskResponseDTO task(int priority, TaskStatus status, UUID id) {
        return new TaskResponseDTO(
                id,
                "task",
                null,
                priority,
                100L,
                status,
                SchedulingAlgorithm.FCFS,
                null,
                null,
                null);
    }
}
