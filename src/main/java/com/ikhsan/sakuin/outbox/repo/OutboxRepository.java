package com.ikhsan.sakuin.outbox.repo;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ikhsan.sakuin.outbox.entity.OutboxEntity;

public interface OutboxRepository extends JpaRepository<OutboxEntity, UUID> {

    @Query(value = """
            SELECT *
            FROM outbox_event
            WHERE status = 'PENDING'
            ORDER BY created_at ASC
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    List<OutboxEntity> findPendingBatchForUpdate(@Param("limit") int limit);

    List<OutboxEntity> findByAggregateId(UUID aggregateId);
}
