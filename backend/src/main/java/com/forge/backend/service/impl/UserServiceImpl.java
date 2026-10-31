package com.forge.backend.service.impl;

import com.forge.backend.dto.UserCreateDTO;
import com.forge.backend.dto.UserResponseDTO;
import com.forge.backend.model.User;
import com.forge.backend.repository.UserRepository;
import com.forge.backend.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Concrete implementation of UserService.
 *
 * Passwords are always stored as BCrypt hashes and never as raw credentials.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public UserResponseDTO createUser(UserCreateDTO createDTO) {
        if (userRepository.existsByUsername(createDTO.username())) {
            throw new IllegalArgumentException("Username already taken: " + createDTO.username());
        }
        if (userRepository.existsByEmail(createDTO.email())) {
            throw new IllegalArgumentException("Email already registered: " + createDTO.email());
        }

        User user = new User();
        user.setUsername(createDTO.username());
        user.setEmail(createDTO.email());
        user.setPasswordHash(passwordEncoder.encode(createDTO.password()));
        user.setRole(normalizeRole(createDTO.role()));

        User saved = userRepository.save(user);
        return toResponse(saved);
    }

    @Override
    public UserResponseDTO getUserById(UUID id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found with id: " + id));
        return toResponse(user);
    }

    @Override
    public UserResponseDTO getUserByUsername(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("User not found with username: " + username));
        return toResponse(user);
    }

    // -------------------------------------------------------------------------
    // Private helpers
    // -------------------------------------------------------------------------

    private UserResponseDTO toResponse(User user) {
        return new UserResponseDTO(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getRole(),
                user.getCreatedAt(),
                user.getUpdatedAt()
        );
    }

    private String normalizeRole(String role) {
        if (role == null || role.isBlank()) {
            return "ROLE_USER";
        }
        String normalized = role.toUpperCase();
        return normalized.startsWith("ROLE_") ? normalized : "ROLE_" + normalized;
    }
}
