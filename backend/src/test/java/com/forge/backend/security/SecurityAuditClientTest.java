package com.forge.backend.security;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SecurityAuditClientTest {

    @Test
    void forwardsEventsAsynchronouslyWithInternalAuthentication() throws Exception {
        AtomicReference<String> requestBody = new AtomicReference<>();
        AtomicReference<String> requestKey = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/security/events", exchange -> {
            requestKey.set(exchange.getRequestHeaders().getFirst("X-Forge-Internal-Key"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(201, -1);
            exchange.close();
        });
        server.start();
        try {
            SecurityAuditClient client = new SecurityAuditClient(
                    JsonMapper.builder().build(),
                    "http://127.0.0.1:" + server.getAddress().getPort(),
                    "test-internal-key");

            client.publish(new SecurityAuditEvent(
                    "AUTH_FAILURE",
                    "user-7",
                    "192.0.2.7",
                    "/api/auth/login",
                    Map.of("reason", "invalid credentials")
            )).get(2, TimeUnit.SECONDS);

            assertThat(requestKey.get()).isEqualTo("test-internal-key");
            assertThat(requestBody.get())
                    .contains("\"eventType\":\"AUTH_FAILURE\"")
                    .contains("\"actor\":\"user-7\"");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void fetchesAlertsAndAuditLogsUsingInternalAuthentication() throws Exception {
        AtomicReference<String> requestKey = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/security/alerts", exchange -> {
            requestKey.set(exchange.getRequestHeaders().getFirst("X-Forge-Internal-Key"));
            respond(exchange, """
                    [{"eventId":"event-1","eventType":"LOGIN_FAILURE","actor":"operator",
                      "sourceIp":"192.0.2.1","resource":"/api/auth/login","severity":"HIGH",
                      "reasons":["brute force"],"details":{"attempts":6},
                      "createdAt":"2026-01-01T10:00:00Z"}]
                    """);
        });
        server.createContext("/internal/security/audit", exchange -> {
            requestKey.set(exchange.getRequestHeaders().getFirst("X-Forge-Internal-Key"));
            respond(exchange, """
                    [{"logId":"log-1","eventId":"event-1","action":"TASK_SUBMITTED",
                      "actor":"operator","details":{"taskId":"task-1"},
                      "createdAt":"2026-01-01T10:00:00Z"}]
                    """);
        });
        server.start();
        try {
            SecurityAuditClient client = new SecurityAuditClient(
                    JsonMapper.builder().build(),
                    "http://127.0.0.1:" + server.getAddress().getPort(),
                    "test-internal-key");

            var alerts = client.getAlerts().get(2, TimeUnit.SECONDS);
            assertThat(requestKey.get()).isEqualTo("test-internal-key");
            assertThat(alerts).hasSize(1);
            assertThat(alerts.get(0).severity()).isEqualTo("HIGH");
            assertThat(alerts.get(0).reasons()).contains("brute force");

            var auditLogs = client.getAuditLogs().get(2, TimeUnit.SECONDS);
            assertThat(requestKey.get()).isEqualTo("test-internal-key");
            assertThat(auditLogs).hasSize(1);
            assertThat(auditLogs.get(0).action()).isEqualTo("TASK_SUBMITTED");
            assertThat(auditLogs.get(0).details()).containsEntry("taskId", "task-1");
        } finally {
            server.stop(0);
        }
    }

    private static void respond(
            com.sun.net.httpserver.HttpExchange exchange,
            String json
    ) throws java.io.IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, body.length);
        try (var response = exchange.getResponseBody()) {
            response.write(body);
        }
    }
}
