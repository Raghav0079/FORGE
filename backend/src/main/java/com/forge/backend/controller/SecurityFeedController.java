package com.forge.backend.controller;

import com.forge.backend.security.SecurityAuditClient;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/security")
@RequiredArgsConstructor
public class SecurityFeedController {

    private final SecurityAuditClient securityAuditClient;

    @GetMapping("/alerts")
    public CompletableFuture<List<SecurityAuditClient.SecurityAlert>> alerts() {
        return securityAuditClient.getAlerts();
    }

    @GetMapping("/audit")
    public CompletableFuture<List<SecurityAuditClient.SecurityAuditLog>> auditLogs() {
        return securityAuditClient.getAuditLogs();
    }
}
