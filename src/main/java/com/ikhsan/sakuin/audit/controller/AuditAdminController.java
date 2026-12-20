package com.ikhsan.sakuin.audit.controller;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ikhsan.sakuin.audit.dto.res.AuditHistoryResponse;
import com.ikhsan.sakuin.audit.service.IAudit;
import com.ikhsan.sakuin.auth.session.annotation.SessionActivity;
import com.ikhsan.sakuin.common.dto.WebResponse;
import com.ikhsan.sakuin.enumerate.AuditAction;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Audit Admin", description = "Admin audit log query APIs")
@RestController
@RequestMapping("/api/admin/audit")
public class AuditAdminController {

    private final IAudit auditService;

    public AuditAdminController(IAudit auditService) {
        this.auditService = auditService;
    }

    @SessionActivity
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "List audit logs (ADMIN only)")
    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<AuditHistoryResponse> list(
            @RequestParam(required = false) UUID actorUserId,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(defaultValue = "20") int limit,
            @RequestParam(required = false) String cursor) {

        return WebResponse.<AuditHistoryResponse>builder()
                .data(auditService.list(actorUserId, action, limit, cursor))
                .build();
    }
}
