package com.forge.backend.integration;

import com.forge.backend.model.Task;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class CppSchedulerClient {

    private final ApplicationEventPublisher eventPublisher;
    private final String host;
    private final int port;
    private final long reconnectDelayMs;
    private final long quantumMs;
    private final Deque<String> pendingMessages = new ArrayDeque<>();
    private final Object connectionMonitor = new Object();

    private volatile boolean running;
    private volatile Socket socket;
    private volatile BufferedWriter writer;
    private Thread connectionThread;

    public CppSchedulerClient(
            ApplicationEventPublisher eventPublisher,
            @Value("${forge.cpp.host:localhost}") String host,
            @Value("${forge.cpp.port:9090}") int port,
            @Value("${forge.cpp.reconnect-delay-ms:2000}") long reconnectDelayMs,
            @Value("${forge.scheduler.round-robin.quantum-ms:500}") long quantumMs) {
        this.eventPublisher = eventPublisher;
        this.host = host;
        this.port = port;
        this.reconnectDelayMs = reconnectDelayMs;
        this.quantumMs = quantumMs;
    }

    @PostConstruct
    public void start() {
        running = true;
        connectionThread = new Thread(this::connectionLoop, "cpp-scheduler-client");
        connectionThread.setDaemon(true);
        connectionThread.start();
    }

    public void submit(Task task) {
        synchronized (connectionMonitor) {
            String message = taskMessage(task);
            try {
                if (writer != null) {
                    writer.write(message);
                    writer.flush();
                } else {
                    pendingMessages.addLast(message);
                }
            } catch (IOException exception) {
                pendingMessages.addLast(message);
                log.warn("C++ scheduler connection failed while submitting task [{}]; queued for retry.",
                        task.getId(), exception);
            }
        }
    }

    public void submitBenchmarkTask(Task task) {
        synchronized (connectionMonitor) {
            if (!isConnected()) {
                throw new IllegalStateException("C++ scheduler is not connected.");
            }
            try {
                writer.write(taskMessage(task));
                writer.flush();
            } catch (IOException exception) {
                throw new IllegalStateException(
                        "Could not submit benchmark task [" + task.getId() + "] to the C++ scheduler.",
                        exception);
            }
        }
    }

    public boolean isConnected() {
        Socket current = socket;
        return writer != null && current != null && !current.isClosed();
    }

    private String taskMessage(Task task) {
        return String.format(
                "{\"type\":\"SUBMIT_TASK\",\"task_id\":\"%s\",\"priority\":%d,"
                        + "\"execution_time_ms\":%d,\"algorithm\":\"%s\",\"quantum_ms\":%d}\n",
                task.getId(), task.getPriority(), task.getExecutionTime(),
                task.getSchedulingAlgorithm().name(), quantumMs);
    }

    private void connectionLoop() {
        while (running) {
            try (Socket connected = new Socket(host, port);
                 BufferedReader reader = new BufferedReader(
                         new InputStreamReader(connected.getInputStream(), StandardCharsets.UTF_8));
                 BufferedWriter connectedWriter = new BufferedWriter(
                         new OutputStreamWriter(connected.getOutputStream(), StandardCharsets.UTF_8))) {
                socket = connected;
                writer = connectedWriter;
                flushPending();
                log.info("Connected to C++ scheduler at {}:{}.", host, port);
                String line;
                while (running && (line = reader.readLine()) != null) {
                    handleEvent(line);
                }
            } catch (IOException exception) {
                if (running) {
                    log.warn("C++ scheduler unavailable at {}:{}; retrying in {}ms.",
                            host, port, reconnectDelayMs);
                }
            } finally {
                socket = null;
                writer = null;
            }
            sleepBeforeReconnect();
        }
    }

    private void flushPending() throws IOException {
        synchronized (connectionMonitor) {
            while (!pendingMessages.isEmpty() && writer != null) {
                writer.write(pendingMessages.peekFirst());
                writer.flush();
                pendingMessages.removeFirst();
            }
        }
    }

    private void handleEvent(String line) {
        try {
            if ("TASK_COMPLETED".equals(stringField(line, "event"))) {
                eventPublisher.publishEvent(new CppTaskCompletedEvent(
                        UUID.fromString(stringField(line, "task_id")),
                        toLocalDateTime(longField(line, "start_time_ms")),
                        toLocalDateTime(longField(line, "end_time_ms")),
                        longField(line, "duration_ms"),
                        longField(line, "waiting_time_ms"),
                        longField(line, "turnaround_time_ms")));
            }
        } catch (RuntimeException exception) {
            log.error("Invalid event received from C++ scheduler: {}", line, exception);
        }
    }

    private static String stringField(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Missing JSON field: " + field);
        }
        return matcher.group(1);
    }

    private static long longField(String json, String field) {
        Matcher matcher = Pattern.compile("\"" + field + "\"\\s*:\\s*(-?\\d+)").matcher(json);
        if (!matcher.find()) {
            throw new IllegalArgumentException("Missing JSON field: " + field);
        }
        return Long.parseLong(matcher.group(1));
    }

    private static LocalDateTime toLocalDateTime(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZoneId.systemDefault());
    }

    private void sleepBeforeReconnect() {
        try {
            TimeUnit.MILLISECONDS.sleep(reconnectDelayMs);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @PreDestroy
    public void stop() {
        running = false;
        Socket current = socket;
        if (current != null) {
            try {
                current.close();
            } catch (IOException exception) {
                log.debug("Error closing C++ scheduler socket.", exception);
            }
        }
        if (connectionThread != null) {
            connectionThread.interrupt();
        }
    }
}
