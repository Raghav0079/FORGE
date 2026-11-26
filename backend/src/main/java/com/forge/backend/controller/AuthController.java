package com.forge.backend.controller;

import com.forge.backend.dto.AuthResponseDTO;
import com.forge.backend.dto.LoginRequestDTO;
import com.forge.backend.dto.RegisterRequestDTO;
import com.forge.backend.dto.TokenRefreshRequestDTO;
import com.forge.backend.security.SecurityAuditClient;
import com.forge.backend.security.SecurityAuditEvent;
import com.forge.backend.service.AuthService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final SecurityAuditClient securityAuditClient;

    @PostMapping("/register")
    public ResponseEntity<AuthResponseDTO> register(@Valid @RequestBody RegisterRequestDTO request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponseDTO> login(
            @Valid @RequestBody LoginRequestDTO request,
            HttpServletRequest servletRequest
    ) {
        try {
            return ResponseEntity.ok(authService.login(request));
        } catch (AuthenticationException exception) {
            securityAuditClient.publish(new SecurityAuditEvent(
                    "AUTH_FAILURE",
                    request.username(),
                    servletRequest.getRemoteAddr(),
                    "/api/auth/login",
                    Map.of("reason", "authentication failed")));
            throw exception;
        }
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponseDTO> refresh(@Valid @RequestBody TokenRefreshRequestDTO request) {
        return ResponseEntity.ok(authService.refresh(request));
    }
}
