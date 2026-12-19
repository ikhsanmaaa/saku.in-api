package com.ikhsan.sakuin.notification.dto.res;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class NotificationResponse {
    private UUID id;
    private String type;
    private String message;
    private Instant readAt;
    private Instant createdAt;
}
