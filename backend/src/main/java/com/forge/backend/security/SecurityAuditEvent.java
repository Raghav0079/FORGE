package com.forge.backend.security;

import java.util.Map;

public record SecurityAuditEvent(
        String eventType,
        String actor,
        String sourceIp,
        String resource,
        Map<String, Object> details
) {
}
