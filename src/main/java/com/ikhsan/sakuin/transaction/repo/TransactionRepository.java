package com.ikhsan.sakuin.transaction.repo;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.ikhsan.sakuin.transaction.entity.TransactionEntity;

public interface TransactionRepository extends JpaRepository<TransactionEntity, UUID> {

    boolean existsByReversalOf(UUID reversalOf);
}
