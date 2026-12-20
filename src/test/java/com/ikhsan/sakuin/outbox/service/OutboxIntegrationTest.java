package com.ikhsan.sakuin.outbox.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.enumerate.OutboxStatus;
import com.ikhsan.sakuin.outbox.entity.OutboxEntity;
import com.ikhsan.sakuin.outbox.repo.OutboxRepository;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.dto.res.TransactionResponse;
import com.ikhsan.sakuin.transaction.service.ITransaction;
import com.ikhsan.sakuin.user.entity.UserEntity;

class OutboxIntegrationTest extends PostgresTestBase {

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Test
    @DisplayName("Transaksi sukses menulis outbox PENDING lalu OutboxPublisher mengubahnya ke PUBLISHED")
    void transactionSuccess_shouldAppendOutboxAndPublishEvent() {
        UserEntity user = newUserWithWallet();
        TopupRequest req = new TopupRequest();
        req.setAmount(new BigDecimal("25000.00"));

        TransactionResponse tx = transactionService.topUp(user.getId(), req);

        List<OutboxEntity> before = outboxRepository.findByAggregateId(tx.getId());
        assertEquals(1, before.size());
        assertEquals(OutboxStatus.PENDING, before.get(0).getStatus());
        assertEquals("TransactionCompleted", before.get(0).getEventType());

        int published = outboxPublisher.publishPendingBatch();
        assertTrue(published >= 1);

        OutboxEntity after = outboxRepository.findById(before.get(0).getId()).orElseThrow();
        assertEquals(OutboxStatus.PUBLISHED, after.getStatus());
        assertNotNull(after.getPublishedAt());
    }

    @Test
    @DisplayName("Rollback transaksi bisnis tidak meninggalkan event di outbox_event")
    void rollbackTransaction_shouldNotLeaveOutboxEvent() {
        UserEntity user = newUserWithWallet();
        long countBefore = outboxRepository.count();

        assertThrows(ResponseStatusException.class,
                () -> transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("50000.00"), "fail")));

        assertEquals(countBefore, outboxRepository.count());
    }

    @Test
    @DisplayName("Event yang gagal publish menaikkan attempts hingga status FAILED")
    void invalidEventType_shouldIncrementAttemptsUntilFailed() {
        OutboxEntity bad = new OutboxEntity();
        bad.setAggregateType("TRANSACTION");
        bad.setAggregateId(UUID.randomUUID());
        bad.setEventType("UnknownEventType");
        bad.setPayload("{}");
        bad.setStatus(OutboxStatus.PENDING);
        bad.setCreatedAt(Instant.now());
        OutboxEntity saved = outboxRepository.saveAndFlush(bad);

        for (int i = 0; i < 5; i++) {
            outboxPublisher.publishPendingBatch();
        }

        OutboxEntity updated = outboxRepository.findById(saved.getId()).orElseThrow();
        assertEquals(5, updated.getAttempts());
        assertEquals(OutboxStatus.FAILED, updated.getStatus());
    }

    @Test
    @DisplayName("Dua publisher paralel tidak mengirim event ganda berkat FOR UPDATE SKIP LOCKED")
    void concurrentPublishers_shouldNotDuplicateEventsWithSkipLocked() throws Exception {
        // Bersihkan event PENDING sisa test sebelumnya
        outboxPublisher.publishPendingBatch();

        UserEntity user = newUserWithWallet();
        int totalEvents = 10;
        for (int i = 0; i < totalEvents; i++) {
            TopupRequest req = new TopupRequest();
            req.setAmount(new BigDecimal("1000.00"));
            transactionService.topUp(user.getId(), req);
        }

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<Integer> f1 = pool.submit(() -> {
            start.await();
            return outboxPublisher.publishPendingBatch();
        });
        Future<Integer> f2 = pool.submit(() -> {
            start.await();
            return outboxPublisher.publishPendingBatch();
        });

        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS));

        int totalPublished = f1.get() + f2.get();
        assertEquals(totalEvents, totalPublished, "setiap event harus dipublish tepat satu kali");
    }
}
