package com.ikhsan.sakuin.auth.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.auth.dto.req.RefreshTokenRequest;
import com.ikhsan.sakuin.auth.dto.req.RegisterUserRequest;
import com.ikhsan.sakuin.auth.dto.res.TokenResponse;
import com.ikhsan.sakuin.auth.security.JwtAuthenticationFilter;
import com.ikhsan.sakuin.auth.service.AuthService;
import com.ikhsan.sakuin.auth.session.service.SessionService;
import com.ikhsan.sakuin.user.dto.res.UserResponse;

@WebMvcTest(controllers = AuthController.class)
@AutoConfigureMockMvc(addFilters = false)
@ContextConfiguration(classes = AuthController.class)
class AuthControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private JwtAuthenticationFilter jwtAuthenticationFilter;

    @MockitoBean
    private SessionService sessionService;

    @Test
    void refresh_shouldReturnNewAccessToken_whenRefreshTokenIsValid() throws Exception {

        // Arrange
        TokenResponse response = TokenResponse.builder()
                .accessToken("new-access-token")
                .build();

        when(authService.refresh(any(RefreshTokenRequest.class)))
                .thenReturn(response);

        // Act & Assert
        mockMvc.perform(
                post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "refreshToken": "valid-refresh-token"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").value("new-access-token"));

        verify(authService).refresh(any(RefreshTokenRequest.class));
    }

    @Test
    void refresh_shouldReturnUnauthorized_whenRefreshTokenIsInvalid() throws Exception {

        // Arrange
        when(authService.refresh(any(RefreshTokenRequest.class)))
                .thenThrow(new ResponseStatusException(HttpStatus.UNAUTHORIZED, "invalid refresh token"));

        // Act & Assert
        mockMvc.perform(
                post("/api/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "refreshToken": "invalid-refresh-token"
                                }
                                """))
                .andExpect(status().isUnauthorized());

        verify(authService).refresh(any(RefreshTokenRequest.class));
    }

    @Test
    void register_shouldReturnUser_whenRequestIsValid() throws Exception {

        // Arrange
        UserResponse response = UserResponse.builder()
                .username("johndoe")
                .email("john@mail.com")
                .phoneNumber("08123456789")
                .build();

        when(authService.register(any(RegisterUserRequest.class)))
                .thenReturn(response);

        // Act & Assert
        mockMvc.perform(
                post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "username": "johndoe",
                                    "name": "John Doe",
                                    "email": "john@mail.com",
                                    "phoneNumber": "08123456789",
                                    "password": "Password1"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.username").value("johndoe"))
                .andExpect(jsonPath("$.data.email").value("john@mail.com"));

        verify(authService).register(any(RegisterUserRequest.class));
    }

    @Test
    void register_shouldReturnBadRequest_whenPasswordIsWeak() throws Exception {

        // Act & Assert
        mockMvc.perform(
                post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "username": "johndoe",
                                    "name": "John Doe",
                                    "email": "john@mail.com",
                                    "password": "weak"
                                }
                                """))
                .andExpect(status().isBadRequest());

        verify(authService, never()).register(any(RegisterUserRequest.class));
    }
}
