package com.forge.backend;

import com.forge.backend.dto.TaskCreateDTO;
import com.forge.backend.dto.UserCreateDTO;
import com.forge.backend.integration.CppSchedulerClient;
import com.forge.backend.integration.CppTaskCompletedEvent;
import com.forge.backend.integration.CppTaskCompletionListener;
import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.TaskExecution;
import com.forge.backend.model.TaskStatus;
import com.forge.backend.repository.TaskExecutionRepository;
import com.forge.backend.repository.TaskRepository;
import com.forge.backend.security.SecurityAuditClient;
import com.forge.backend.service.TaskService;
import com.forge.backend.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;

@SpringBootTest
@ActiveProfiles("test")
class Phase2IntegrationTest {

    @Autowired
    private UserService userService;

    @Autowired
    private TaskService taskService;

    @Autowired
    private TaskRepository taskRepository;

    @Autowired
    private TaskExecutionRepository taskExecutionRepository;

    @Autowired
    private CppTaskCompletionListener completionListener;

    @MockitoBean
    private SecurityAuditClient securityAuditClient;

    @BeforeEach
    void clearData() {
        taskExecutionRepository.deleteAll();
        taskRepository.deleteAll();
    }

    @AfterEach
    void clearExecutions() {
        taskExecutionRepository.deleteAll();
        taskRepository.deleteAll();
    }

    @Test
    void persistsUserTaskAndCppCompletionMetrics() {
        var user = userService.createUser(new UserCreateDTO(
                "phase2-" + UUID.randomUUID().toString().substring(0, 8),
                "phase2-" + UUID.randomUUID() + "@example.com",
                "password-123",
                null));
        assertNotNull(user.id());

        var task = taskService.submitTask(new TaskCreateDTO(
                "phase2 integration task",
                "native completion persistence",
                "{}",
                5,
                10L,
                SchedulingAlgorithm.ROUND_ROBIN));
        assertNotNull(task.id());
        assertEquals(TaskStatus.CREATED, task.status());
        assertTrue(taskRepository.existsById(task.id()));
        verify(securityAuditClient).publish(argThat(event ->
                event.eventType().equals("TASK_SUBMITTED")
                        && event.details().get("taskId").equals(task.id().toString())
                        && event.details().get("payload").equals("{}")));

        taskService.queueTask(task.id());
        LocalDateTime start = LocalDateTime.now().minusNanos(10_000_000);
        LocalDateTime end = LocalDateTime.now();
        completionListener.onTaskCompleted(new CppTaskCompletedEvent(
                task.id(), start, end, 10L, 3L, 13L));

        assertEquals(TaskStatus.COMPLETED, taskRepository.findById(task.id()).orElseThrow().getStatus());
        TaskExecution execution = taskExecutionRepository.findByTaskId(task.id()).stream()
                .findFirst()
                .orElseThrow();
        assertEquals(TaskStatus.COMPLETED, execution.getStatus());
        assertNotNull(execution.getWaitingTimeMs());
        assertNotNull(execution.getTurnaroundTimeMs());
        assertEquals(3L, execution.getWaitingTimeMs());
        assertEquals(13L, execution.getTurnaroundTimeMs());
    }

    @Test
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    void clientFormatsSubmissionAndDeserializesCompletionEvent() throws Exception {
        try (ServerSocket server = new ServerSocket(0)) {
            AtomicReference<CppTaskCompletedEvent> completed = new AtomicReference<>();
            ApplicationEventPublisher publisher = event -> {
                if (event instanceof CppTaskCompletedEvent completion) {
                    completed.set(completion);
                }
            };
            CppSchedulerClient client = new CppSchedulerClient(
                    publisher, "localhost", server.getLocalPort(), 10L, 500L);
            client.start();

            try (Socket accepted = server.accept();
                 BufferedReader reader = new BufferedReader(new InputStreamReader(
                         accepted.getInputStream(), StandardCharsets.UTF_8));
                 BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(
                         accepted.getOutputStream(), StandardCharsets.UTF_8))) {
                UUID taskId = UUID.randomUUID();
                com.forge.backend.model.Task task = com.forge.backend.model.Task.builder()
                        .id(taskId)
                        .priority(7)
                        .executionTime(20L)
                        .schedulingAlgorithm(SchedulingAlgorithm.FCFS)
                        .build();
                client.submit(task);
                String submission = reader.readLine();
                assertTrue(submission.contains("\"type\":\"SUBMIT_TASK\""));
                assertTrue(submission.contains("\"task_id\":\"" + taskId + "\""));
                assertTrue(submission.contains("\"algorithm\":\"FCFS\""));

                writer.write("{\"event\":\"TASK_COMPLETED\",\"task_id\":\"" + taskId
                        + "\",\"start_time_ms\":1000,\"end_time_ms\":1020,\"duration_ms\":20"
                        + ",\"waiting_time_ms\":4,\"turnaround_time_ms\":24}\n");
                writer.flush();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (completed.get() == null && System.nanoTime() < deadline) {
                    Thread.sleep(10);
                }
                assertNotNull(completed.get());
                assertEquals(taskId, completed.get().taskId());
                assertEquals(4L, completed.get().waitingTimeMs());
                assertEquals(24L, completed.get().turnaroundTimeMs());
            } finally {
                client.stop();
            }
        }
    }
}
