package com.ikhsan.sakuin.reconciliation.service;

import java.util.UUID;

import com.ikhsan.sakuin.reconciliation.dto.res.ReconciliationRunResponse;

public interface IReconciliation {

    ReconciliationRunResponse runReconciliation(UUID actorUserId);
}
