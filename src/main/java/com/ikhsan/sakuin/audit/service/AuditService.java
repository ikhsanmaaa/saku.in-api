package com.ikhsan.sakuin.audit.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ikhsan.sakuin.audit.dto.res.AuditHistoryResponse;
import com.ikhsan.sakuin.audit.dto.res.AuditLogResponse;
import com.ikhsan.sakuin.audit.entity.AuditLogEntity;
import com.ikhsan.sakuin.audit.repo.AuditLogRepository;
import com.ikhsan.sakuin.enumerate.AuditAction;

@Service
public class AuditService implements IAudit {

    private final AuditLogRepository repository;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AuditService(AuditLogRepository repository, ObjectMapper objectMapper, Clock clock) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void record(UUID actorUserId, AuditAction action, String targetType, UUID targetId,
            Map<String, Object> detail) {
        String detailJson = null;
        if (detail != null && !detail.isEmpty()) {
            try {
                detailJson = objectMapper.writeValueAsString(detail);
            } catch (JsonProcessingException ex) {
                throw new IllegalStateException("Gagal serialisasi detail audit", ex);
            }
        }

        AuditLogEntity entity = AuditLogEntity.builder()
                .actorUserId(actorUserId)
                .action(action)
                .targetType(targetType)
                .targetId(targetId)
                .detail(detailJson)
                .ipAddress(resolveCurrentIpAddress())
                .createdAt(clock.instant())
                .build();
        repository.save(entity);
    }

    private String resolveCurrentIpAddress() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String forwarded = attrs.getRequest().getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return attrs.getRequest().getRemoteAddr();
        }
        return null;
    }

    @Override
    @Transactional(readOnly = true)
    public AuditHistoryResponse list(UUID actorUserId, AuditAction action, int limit, String cursor) {
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("limit harus antara 1 sampai 100");
        }

        PageRequest page = PageRequest.of(0, limit + 1);
        List<AuditLogEntity> rows;
        if (cursor == null || cursor.isBlank()) {
            rows = repository.findFirstPage(actorUserId, action, page);
        } else {
            String[] parts = decodeCursor(cursor);
            rows = repository.findAfterCursor(actorUserId, action,
                    Instant.parse(parts[0]), UUID.fromString(parts[1]), page);
        }

        boolean hasNext = rows.size() > limit;
        List<AuditLogEntity> pageItems = hasNext ? rows.subList(0, limit) : rows;
        String nextCursor = hasNext ? encodeCursor(pageItems.get(pageItems.size() - 1)) : null;

        return new AuditHistoryResponse(pageItems.stream().map(this::toResponse).toList(), nextCursor);
    }

    private AuditLogResponse toResponse(AuditLogEntity entity) {
        return AuditLogResponse.builder()
                .id(entity.getId())
                .actorUserId(entity.getActorUserId())
                .action(entity.getAction().name())
                .targetType(entity.getTargetType())
                .targetId(entity.getTargetId())
                .detail(entity.getDetail())
                .ipAddress(entity.getIpAddress())
                .createdAt(entity.getCreatedAt())
                .build();
    }

    private String encodeCursor(AuditLogEntity entity) {
        String raw = entity.getCreatedAt().toString() + "|" + entity.getId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private String[] decodeCursor(String cursor) {
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(cursor.trim()), StandardCharsets.UTF_8);
            String[] parts = decoded.split("\\|");
            if (parts.length != 2) {
                throw new IllegalArgumentException("cursor tidak valid");
            }
            return parts;
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("cursor tidak valid");
        }
    }
}
