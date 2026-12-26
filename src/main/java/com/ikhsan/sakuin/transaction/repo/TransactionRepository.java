package com.ikhsan.sakuin.transaction.repo;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.enumerate.TransactionType;
import com.ikhsan.sakuin.transaction.entity.TransactionEntity;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;

public interface TransactionRepository extends JpaRepository<TransactionEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TransactionEntity t WHERE t.id = :id")
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "3000"))
    Optional<TransactionEntity> findByIdForUpdate(@Param("id") UUID id);

    boolean existsByReversalOf(UUID reversalOf);

    @Query("""
            select coalesce(sum(t.amount), 0)
            from TransactionEntity t
            where t.senderWallet.id = :walletId
              and t.status = :status
              and t.type in :types
              and t.reversalOf is null
              and t.createdAt >= :since
            """)
    BigDecimal sumOutgoingAmountSince(@Param("walletId") UUID walletId,
            @Param("status") TransactionStatus status,
            @Param("types") Collection<TransactionType> types,
            @Param("since") Instant since);

    @Query("""
            select count(t)
            from TransactionEntity t
            where t.senderWallet.id = :walletId
              and t.status = :status
              and t.type in :types
              and t.reversalOf is null
              and t.createdAt >= :since
            """)
    long countOutgoingSince(@Param("walletId") UUID walletId,
            @Param("status") TransactionStatus status,
            @Param("types") Collection<TransactionType> types,
            @Param("since") Instant since);

    long countBySenderWalletIdAndStatus(UUID senderWalletId, TransactionStatus status);

    @Query("""
            select t from TransactionEntity t
            left join t.senderWallet sw
            left join t.receiverWallet rw
            where (sw.id = :walletId or rw.id = :walletId)
              and (:type is null or t.type = :type)
              and (:status is null or t.status = :status)
            order by t.createdAt desc, t.id desc
            """)
    List<TransactionEntity> findHistoryFirstPage(
            @Param("walletId") UUID walletId,
            @Param("type") TransactionType type,
            @Param("status") TransactionStatus status,
            Pageable pageable);

    @Query("""
            select t from TransactionEntity t
            left join t.senderWallet sw
            left join t.receiverWallet rw
            where (sw.id = :walletId or rw.id = :walletId)
              and (:type is null or t.type = :type)
              and (:status is null or t.status = :status)
              and (t.createdAt < :cursorTime or (t.createdAt = :cursorTime and t.id < :cursorId))
            order by t.createdAt desc, t.id desc
            """)
    List<TransactionEntity> findHistoryAfterCursor(
            @Param("walletId") UUID walletId,
            @Param("type") TransactionType type,
            @Param("status") TransactionStatus status,
            @Param("cursorTime") Instant cursorTime,
            @Param("cursorId") UUID cursorId,
            Pageable pageable);

    @Query("""
            select t from TransactionEntity t
            left join t.senderWallet sw
            left join t.receiverWallet rw
            where t.id = :id
              and (sw.id = :walletId or rw.id = :walletId)
            """)
    Optional<TransactionEntity> findByIdAndWallet(@Param("id") UUID id, @Param("walletId") UUID walletId);
}
