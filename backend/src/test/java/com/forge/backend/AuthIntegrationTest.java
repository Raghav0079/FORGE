package com.forge.backend;

import com.forge.backend.model.User;
import com.forge.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.emptyString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @BeforeEach
    void cleanUsers() {
        userRepository.deleteAll();
    }

    @Test
    void registersWithBcryptAndReturnsTokensOnLogin() throws Exception {
        String username = "auth-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String password = "password-123";
        String registerBody = """
                {"username":"%s","email":"%s@example.com","password":"%s"}
                """.formatted(username, username, password);

        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accessToken", not(emptyString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyString())))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.role").value("ROLE_USER"));
        User user = userRepository.findByUsername(username).orElseThrow();
        org.junit.jupiter.api.Assertions.assertNotEquals(password, user.getPasswordHash());
        org.junit.jupiter.api.Assertions.assertTrue(user.getPasswordHash().startsWith("$2"));

        String loginBody = """
                {"username":"%s","password":"%s"}
                """.formatted(username, password);
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken", not(emptyString())))
                .andExpect(jsonPath("$.refreshToken", not(emptyString())));
    }

    @Test
    void protectsTaskSubmissionAndAllowsAuthenticatedUser() throws Exception {
        mockMvc.perform(post("/api/tasks")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validTaskJson()))
                .andExpect(status().isUnauthorized());

        String username = "task-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String registerBody = """
                {"username":"%s","email":"%s@example.com","password":"password-123"}
                """.formatted(username, username);
        String authResponse = mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registerBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String accessToken = extractJsonString(authResponse, "accessToken");

        mockMvc.perform(post("/api/tasks")
                        .header("Authorization", "Bearer " + accessToken)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validTaskJson()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    private String validTaskJson() {
        return """
                {
                  "name":"secured task",
                  "description":"auth test",
                  "payload":"{}",
                  "priority":5,
                  "executionTime":10,
                  "schedulingAlgorithm":"FCFS"
                }
                """;
    }

    private String extractJsonString(String json, String field) {
        String marker = "\"" + field + "\":\"";
        int start = json.indexOf(marker);
        org.junit.jupiter.api.Assertions.assertTrue(start >= 0);
        start += marker.length();
        int end = json.indexOf('"', start);
        return json.substring(start, end);
    }
}
