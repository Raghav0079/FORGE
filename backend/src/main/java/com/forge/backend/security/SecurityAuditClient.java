package com.forge.backend.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

@Slf4j
@Component
public class SecurityAuditClient {

    private final JsonMapper jsonMapper;
    private final HttpClient httpClient;
    private final String baseUrl;
    private final String internalKey;

    public SecurityAuditClient(
            JsonMapper jsonMapper,
            @Value("${forge.security.audit.base-url:http://localhost:8081}") String baseUrl,
            @Value("${forge.security.audit.internal-key:local-security-token}") String internalKey
    ) {
        this.jsonMapper = jsonMapper;
        this.baseUrl = baseUrl;
        this.internalKey = internalKey;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    public CompletableFuture<Void> publish(SecurityAuditEvent event) {
        byte[] body = jsonMapper.writeValueAsBytes(event);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/internal/security/events"))
                .timeout(Duration.ofSeconds(3))
                .header("Content-Type", "application/json")
                .header("X-Forge-Internal-Key", internalKey)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body))
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .thenAccept(response -> {
                    if (response.statusCode() < 200 || response.statusCode() >= 300) {
                        log.warn("Security audit service rejected event [{}] with status {}.",
                                event.eventType(), response.statusCode());
                    }
                })
                .whenComplete((ignored, error) -> {
                    if (error != null) {
                        log.warn("Could not forward security audit event [{}].",
                                event.eventType(), error);
                    }
                });
    }
}
