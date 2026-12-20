package com.ikhsan.sakuin.reconciliation.repo;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.ikhsan.sakuin.reconciliation.entity.ReconciliationRunEntity;

public interface ReconciliationRunRepository extends JpaRepository<ReconciliationRunEntity, UUID> {
}
