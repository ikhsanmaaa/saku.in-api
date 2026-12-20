package com.ikhsan.sakuin.reconciliation.repo;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.ikhsan.sakuin.reconciliation.entity.ReconciliationIssueEntity;

public interface ReconciliationIssueRepository extends JpaRepository<ReconciliationIssueEntity, UUID> {

    List<ReconciliationIssueEntity> findByRunId(UUID runId);
}
