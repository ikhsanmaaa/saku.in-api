package com.ikhsan.sakuin.reconciliation.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.ikhsan.sakuin.auth.session.annotation.SessionActivity;
import com.ikhsan.sakuin.common.dto.WebResponse;
import com.ikhsan.sakuin.reconciliation.dto.res.ReconciliationRunResponse;
import com.ikhsan.sakuin.reconciliation.service.IReconciliation;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Reconciliation Admin", description = "Admin reconciliation APIs")
@RestController
@RequestMapping("/api/admin/reconciliation")
public class ReconciliationAdminController {

    private final IReconciliation reconciliationService;

    public ReconciliationAdminController(IReconciliation reconciliationService) {
        this.reconciliationService = reconciliationService;
    }

    @SessionActivity
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Trigger reconciliation run (ADMIN only)")
    @PostMapping(path = "/run", produces = MediaType.APPLICATION_JSON_VALUE)
    public WebResponse<ReconciliationRunResponse> run(Authentication authentication) {
        UUID actorId = (UUID) authentication.getPrincipal();
        return WebResponse.<ReconciliationRunResponse>builder()
                .data(reconciliationService.runReconciliation(actorId))
                .build();
    }
}
