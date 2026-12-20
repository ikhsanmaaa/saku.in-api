package com.ikhsan.sakuin.audit.repo;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ikhsan.sakuin.audit.entity.AuditLogEntity;
import com.ikhsan.sakuin.enumerate.AuditAction;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, UUID> {

    @Query("""
            select a from AuditLogEntity a
            where (:actorUserId is null or a.actorUserId = :actorUserId)
              and (:action is null or a.action = :action)
            order by a.createdAt desc, a.id desc
            """)
    List<AuditLogEntity> findFirstPage(
            @Param("actorUserId") UUID actorUserId,
            @Param("action") AuditAction action,
            Pageable pageable);

    @Query("""
            select a from AuditLogEntity a
            where (:actorUserId is null or a.actorUserId = :actorUserId)
              and (:action is null or a.action = :action)
              and (a.createdAt < :cursorTime or (a.createdAt = :cursorTime and a.id < :cursorId))
            order by a.createdAt desc, a.id desc
            """)
    List<AuditLogEntity> findAfterCursor(
            @Param("actorUserId") UUID actorUserId,
            @Param("action") AuditAction action,
            @Param("cursorTime") Instant cursorTime,
            @Param("cursorId") UUID cursorId,
            Pageable pageable);

    long countByAction(AuditAction action);
}
