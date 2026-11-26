package com.forge.backend;

import com.forge.backend.dto.TaskCreateDTO;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.User;
import com.forge.backend.security.JwtTokenProvider;
import com.forge.backend.repository.TaskExecutionRepository;
import com.forge.backend.repository.TaskRepository;
import com.forge.backend.repository.UserRepository;
import com.forge.backend.service.TaskService;
import com.forge.backend.storage.TaskStorageEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DatabaseStorageMetricsTest {

    @Autowired
    private TaskService taskService;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TaskStorageEngine taskStorageEngine;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private TaskExecutionRepository taskExecutionRepository;

    @BeforeEach
    void clearStorageState() {
        taskExecutionRepository.deleteAll();
        taskRepository.deleteAll();
        taskStorageEngine.rebuildIndex();
    }

    @Test
    void reportsBufferPoolIndexesQueriesAndTransactions() throws Exception {
        var task = taskService.submitTask(new TaskCreateDTO(
                "storage metrics",
                "database telemetry test",
                "{}",
                4,
                100L,
                SchedulingAlgorithm.FCFS));
        taskStorageEngine.readTask(task.id(), () -> {
            throw new AssertionError("Expected the task page to be resident in the buffer pool.");
        });
        User user = new User();
        user.setUsername("metrics-admin");
        user.setEmail("metrics-admin@example.test");
        user.setPasswordHash("not-used");
        user.setRole("ADMIN");
        user = userRepository.save(user);
        String token = jwtTokenProvider.generateAccessToken(
                com.forge.backend.security.UserPrincipal.from(user));

        mockMvc.perform(get("/api/metrics/database")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.indexedTaskCount").value(1))
                .andExpect(jsonPath("$.bufferPool.hits").value(org.hamcrest.Matchers.greaterThan(0.0)))
                .andExpect(jsonPath("$.queries.queryCount").value(org.hamcrest.Matchers.greaterThan(0.0)))
                .andExpect(jsonPath("$.transactions.count").value(org.hamcrest.Matchers.greaterThan(0.0)));
    }
}
