package com.forge.backend.dto;

import java.util.UUID;

public record AuthResponseDTO(
        String accessToken,
        String refreshToken,
        String tokenType,
        UUID userId,
        String username,
        String role) {
}
