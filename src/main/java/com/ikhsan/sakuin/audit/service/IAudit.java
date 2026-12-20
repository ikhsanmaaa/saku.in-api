package com.ikhsan.sakuin.audit.service;

import java.util.Map;
import java.util.UUID;

import com.ikhsan.sakuin.audit.dto.res.AuditHistoryResponse;
import com.ikhsan.sakuin.enumerate.AuditAction;

public interface IAudit {

    void record(UUID actorUserId, AuditAction action, String targetType, UUID targetId, Map<String, Object> detail);

    AuditHistoryResponse list(UUID actorUserId, AuditAction action, int limit, String cursor);
}
