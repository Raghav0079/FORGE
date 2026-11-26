package com.forge.backend.storage;

import com.forge.backend.dto.TaskResponseDTO;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.TaskStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
