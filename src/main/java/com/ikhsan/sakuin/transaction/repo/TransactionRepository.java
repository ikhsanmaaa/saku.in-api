package com.ikhsan.sakuin.transaction.repo;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.enumerate.TransactionType;
import com.ikhsan.sakuin.transaction.entity.TransactionEntity;

public interface TransactionRepository extends JpaRepository<TransactionEntity, UUID> {

    boolean existsByReversalOf(UUID reversalOf);

    @Query("""
            select coalesce(sum(t.amount), 0)
            from TransactionEntity t
            where t.senderWallet.id = :walletId
              and t.status = :status
              and t.type in :types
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
              and t.createdAt >= :since
            """)
    long countOutgoingSince(@Param("walletId") UUID walletId,
            @Param("status") TransactionStatus status,
            @Param("types") Collection<TransactionType> types,
            @Param("since") Instant since);

    long countBySenderWalletIdAndStatus(UUID senderWalletId, TransactionStatus status);
}
