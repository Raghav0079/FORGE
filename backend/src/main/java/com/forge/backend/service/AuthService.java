package com.forge.backend.service;

import com.forge.backend.dto.AuthResponseDTO;
import com.forge.backend.dto.LoginRequestDTO;
import com.forge.backend.dto.RegisterRequestDTO;
import com.forge.backend.dto.TokenRefreshRequestDTO;

public interface AuthService {

    AuthResponseDTO register(RegisterRequestDTO request);

    AuthResponseDTO login(LoginRequestDTO request);

    AuthResponseDTO refresh(TokenRefreshRequestDTO request);
}
