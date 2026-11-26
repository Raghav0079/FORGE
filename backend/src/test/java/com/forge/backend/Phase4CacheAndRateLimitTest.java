package com.forge.backend;

import com.forge.backend.dto.TaskCreateDTO;
import com.forge.backend.dto.WorkerCreateDTO;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.service.TaskService;
import com.forge.backend.service.WorkerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class Phase4CacheAndRateLimitTest {

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private TaskService taskService;

    @Autowired
    private WorkerService workerService;

    @BeforeEach
    void clearCaches() {
        cacheManager.getCache("tasks").clear();
        cacheManager.getCache("workers").clear();
    }

    @Test
    void cachesTaskLookupsAndEvictsAfterStateTransition() {
        var task = taskService.submitTask(new TaskCreateDTO(
                "cache test",
                "task cache integration",
                "{}",
                5,
                10L,
                SchedulingAlgorithm.FCFS
        ));

        assertNull(cacheManager.getCache("tasks").get(task.id()));
        taskService.getTaskById(task.id());
        assertNotNull(cacheManager.getCache("tasks").get(task.id()));

        taskService.cancelTask(task.id());
        assertNull(cacheManager.getCache("tasks").get(task.id()));
        assertEquals(TaskStatus.CANCELLED, taskService.getTaskById(task.id()).status());
    }

    @Test
    void evictsCachedWorkerListWhenWorkersChange() {
        int initialWorkerCount = workerService.getAllWorkers().size();
        workerService.registerWorker(new WorkerCreateDTO("worker-" + UUID.randomUUID()));
        assertEquals(initialWorkerCount + 1, workerService.getAllWorkers().size());

        workerService.registerWorker(new WorkerCreateDTO("worker-" + UUID.randomUUID()));
        assertEquals(initialWorkerCount + 2, workerService.getAllWorkers().size());
    }
}
