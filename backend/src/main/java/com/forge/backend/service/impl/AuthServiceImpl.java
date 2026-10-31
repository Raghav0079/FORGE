package com.forge.backend.service.impl;

import com.forge.backend.dto.AuthResponseDTO;
import com.forge.backend.dto.LoginRequestDTO;
import com.forge.backend.dto.RegisterRequestDTO;
import com.forge.backend.dto.TokenRefreshRequestDTO;
import com.forge.backend.model.User;
import com.forge.backend.repository.UserRepository;
import com.forge.backend.security.ForgeUserDetailsService;
import com.forge.backend.security.JwtTokenProvider;
import com.forge.backend.security.UserPrincipal;
import com.forge.backend.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final ForgeUserDetailsService userDetailsService;
    private final JwtTokenProvider tokenProvider;

    @Override
    @Transactional
    public AuthResponseDTO register(RegisterRequestDTO request) {
        if (userRepository.existsByUsername(request.username())) {
            throw new IllegalArgumentException("Username already taken: " + request.username());
        }
        if (userRepository.existsByEmail(request.email())) {
            throw new IllegalArgumentException("Email already registered: " + request.email());
        }

        User user = new User();
        user.setUsername(request.username());
        user.setEmail(request.email());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole("ROLE_USER");
        User saved = userRepository.save(user);
        UserPrincipal principal = UserPrincipal.from(saved);
        return tokensFor(principal, tokenProvider.generateRefreshToken(principal));
    }

    @Override
    public AuthResponseDTO login(LoginRequestDTO request) {
        String username = userRepository.findByUsername(request.username())
                .map(User::getUsername)
                .orElseGet(() -> userRepository.findByEmail(request.username())
                        .map(User::getUsername)
                        .orElse(request.username()));
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(username, request.password()));
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return tokensFor(principal, tokenProvider.generateRefreshToken(principal));
    }

    @Override
    public AuthResponseDTO refresh(TokenRefreshRequestDTO request) {
        String refreshToken = request.refreshToken();
        if (!tokenProvider.validateToken(refreshToken) || !tokenProvider.isRefreshToken(refreshToken)) {
            throw new IllegalArgumentException("Invalid refresh token");
        }
        UserPrincipal principal = (UserPrincipal) userDetailsService
                .loadUserByUsername(tokenProvider.getUsername(refreshToken));
        return new AuthResponseDTO(
                tokenProvider.generateAccessToken(principal),
                refreshToken,
                "Bearer",
                principal.getUserId(),
                principal.getUsername(),
                principal.getAuthorities().iterator().next().getAuthority());
    }

    private AuthResponseDTO tokensFor(UserPrincipal principal, String refreshToken) {
        return new AuthResponseDTO(
                tokenProvider.generateAccessToken(principal),
                refreshToken,
                "Bearer",
                principal.getUserId(),
                principal.getUsername(),
                principal.getAuthorities().iterator().next().getAuthority());
    }
}
