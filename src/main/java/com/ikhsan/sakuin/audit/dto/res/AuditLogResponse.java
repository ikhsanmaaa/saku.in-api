package com.ikhsan.sakuin.audit.dto.res;

import java.time.Instant;
import java.util.UUID;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class AuditLogResponse {
    private UUID id;
    private UUID actorUserId;
    private String action;
    private String targetType;
    private UUID targetId;
    private String detail;
    private String ipAddress;
    private Instant createdAt;
}
