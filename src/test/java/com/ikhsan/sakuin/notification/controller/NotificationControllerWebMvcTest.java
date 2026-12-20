package com.ikhsan.sakuin.notification.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.ikhsan.sakuin.auth.security.JwtAuthenticationFilter;
import com.ikhsan.sakuin.auth.security.JwtService;
import com.ikhsan.sakuin.auth.session.interceptor.SessionActivityInterceptor;
import com.ikhsan.sakuin.auth.session.service.SessionService;
import com.ikhsan.sakuin.common.config.SecurityConfig;
import com.ikhsan.sakuin.common.config.WebMvcConfig;
import com.ikhsan.sakuin.common.exception.GlobalExceptionHandler;
import com.ikhsan.sakuin.notification.dto.res.NotificationResponse;
import com.ikhsan.sakuin.notification.service.INotification;

@ActiveProfiles("test")
@WebMvcTest(controllers = NotificationController.class)
@ContextConfiguration(classes = {
        NotificationController.class,
        GlobalExceptionHandler.class,
        SecurityConfig.class,
        WebMvcConfig.class,
        JwtAuthenticationFilter.class,
        JwtService.class,
        SessionActivityInterceptor.class
})
@TestPropertySource(properties = {
        "jwt.secret=hwDe+1mWsxCXpK48PDrwlXCF2ioFhbSpmxcmWTvZbR0=",
        "jwt.access-token-expiration=900000"
})
class NotificationControllerWebMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private INotification notificationService;

    @MockitoBean
    private SessionService sessionService;

    @Test
    void list_shouldReturnUnauthorized_whenNoToken() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void list_shouldReturnNotifications_whenAuthenticated() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID notifId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);
        when(notificationService.getMyNotifications(userId)).thenReturn(List.of(
                NotificationResponse.builder()
                        .id(notifId)
                        .type("TRANSFER")
                        .message("Anda menerima TRANSFER sebesar 30000.00")
                        .createdAt(Instant.now())
                        .build()));

        mockMvc.perform(get("/api/notifications")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(notifId.toString()))
                .andExpect(jsonPath("$.data[0].type").value("TRANSFER"));
    }

    @Test
    void markAsRead_shouldReturnUpdatedNotification() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID notifId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId, "USER", sessionId);
        when(sessionService.isSessionValid(sessionId)).thenReturn(true);
        when(notificationService.markAsRead(userId, notifId)).thenReturn(
                NotificationResponse.builder()
                        .id(notifId)
                        .type("TRANSFER")
                        .message("Anda menerima TRANSFER sebesar 30000.00")
                        .readAt(Instant.now())
                        .createdAt(Instant.now())
                        .build());

        mockMvc.perform(post("/api/notifications/" + notifId + "/read")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(notifId.toString()))
                .andExpect(jsonPath("$.data.readAt").isNotEmpty());
    }
}
