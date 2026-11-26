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
}
