package com.forge.backend;

import com.forge.backend.dto.TaskCreateDTO;
import com.forge.backend.dto.WorkerCreateDTO;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.service.TaskService;
import com.forge.backend.service.WorkerService;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "forge.rate-limit.capacity=2",
        "forge.rate-limit.refill-tokens-per-second=0.1"
})
class Phase4CacheAndRateLimitTest {

    @Autowired
    private CacheManager cacheManager;

    @Autowired
    private TaskService taskService;

    @Autowired
    private WorkerService workerService;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MeterRegistry meterRegistry;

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

    @Test
    void enforcesBurstLimitAndReturnsRateLimitHeaders() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-RateLimit-Limit", "2"))
                .andExpect(header().string("X-RateLimit-Remaining", "1"));
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-RateLimit-Remaining", "0"));
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("X-RateLimit-Limit", "2"))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(header().string("Retry-After", "10"));
        org.assertj.core.api.Assertions.assertThat(
                meterRegistry.get("forge.rate_limit.rejections").counter().count())
                .isEqualTo(1.0);
    }
}
