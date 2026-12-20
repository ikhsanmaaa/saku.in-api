package com.ikhsan.sakuin.notification.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ikhsan.sakuin.auth.session.annotation.SessionActivity;
import com.ikhsan.sakuin.common.dto.WebResponse;
import com.ikhsan.sakuin.notification.dto.res.NotificationResponse;
import com.ikhsan.sakuin.notification.service.INotification;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Notification", description = "In-app notifications")
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final INotification notificationService;

    public NotificationController(INotification notificationService) {
        this.notificationService = notificationService;
    }

    @SessionActivity
    @Operation(summary = "List my notifications")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<List<NotificationResponse>> list(Authentication authentication) {
        UUID userId = (UUID) authentication.getPrincipal();
        return WebResponse.<List<NotificationResponse>>builder()
                .data(notificationService.getMyNotifications(userId))
                .build();
    }

    @SessionActivity
    @Operation(summary = "Mark notification as read")
    @PostMapping(path = "/{id}/read", produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<NotificationResponse> markAsRead(Authentication authentication,
            @PathVariable("id") UUID notificationId) {
        UUID userId = (UUID) authentication.getPrincipal();
        return WebResponse.<NotificationResponse>builder()
                .data(notificationService.markAsRead(userId, notificationId))
                .build();
    }
}
