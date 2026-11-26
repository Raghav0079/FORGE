package com.forge.backend.integration;

import com.forge.backend.model.SchedulingAlgorithm;
import com.forge.backend.model.Task;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class CppSchedulerClientTest {

    @Test
    void submitsBenchmarkTasksDirectlyOverConnectedSocket() throws Exception {
        try (ServerSocket mockCore = new ServerSocket(0)) {
            mockCore.setSoTimeout(2_000);
            CppSchedulerClient client = new CppSchedulerClient(
                    event -> {},
                    "127.0.0.1",
                    mockCore.getLocalPort(),
                    25,
                    500);
            client.start();
            try (Socket connection = mockCore.accept();
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                while (!client.isConnected() && System.nanoTime() < deadline) {
                    Thread.sleep(10);
                }
                assertThat(client.isConnected()).isTrue();

                UUID taskId = UUID.randomUUID();
                Task task = Task.builder()
                        .id(taskId)
                        .priority(7)
                        .executionTime(35L)
                        .schedulingAlgorithm(SchedulingAlgorithm.FCFS)
                        .build();
                client.submitBenchmarkTask(task);

                assertThat(reader.readLine())
                        .contains("\"type\":\"SUBMIT_TASK\"")
                        .contains("\"task_id\":\"" + taskId + "\"")
                        .contains("\"execution_time_ms\":35")
                        .contains("\"algorithm\":\"FCFS\"");
            } finally {
                client.stop();
            }
        }
    }
}
