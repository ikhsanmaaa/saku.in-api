package com.ikhsan.sakuin.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.notification.dto.res.NotificationResponse;
import com.ikhsan.sakuin.outbox.event.TransactionCompletedEvent;
import com.ikhsan.sakuin.outbox.event.TransactionReversedEvent;
import com.ikhsan.sakuin.outbox.service.OutboxPublisher;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.TransferRequest;
import com.ikhsan.sakuin.transaction.service.ITransaction;
import com.ikhsan.sakuin.user.entity.UserEntity;

class NotificationIntegrationTest extends PostgresTestBase {

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Autowired
    private INotification notificationService;

    @Autowired
    private NotificationEventListener notificationEventListener;

    @Test
    @DisplayName("Transfer sukses + outbox publish menghasilkan 1 notifikasi penerima; markAsRead & isolasi user jalan")
    void transferAndPublish_shouldCreateOneNotificationAndSupportMarkAsRead() {
        UserEntity sender = newUserWithWallet();
        UserEntity receiver = newUserWithWallet();

        TopupRequest topup = new TopupRequest();
        topup.setAmount(new BigDecimal("100000.00"));
        transactionService.topUp(sender.getId(), topup);

        TransferRequest transfer = new TransferRequest();
        transfer.setReceiverUsername(receiver.getUsername());
        transfer.setAmount(new BigDecimal("30000.00"));
        transactionService.transfer(sender.getId(), transfer);

        while (outboxPublisher.publishPendingBatch() > 0) {
            // drain seluruh pending batch
        }

        List<NotificationResponse> notifications = notificationService.getMyNotifications(receiver.getId());
        assertEquals(1, notifications.size());
        assertEquals("TRANSFER", notifications.get(0).getType());
        assertNull(notifications.get(0).getReadAt());

        NotificationResponse read = notificationService.markAsRead(receiver.getId(), notifications.get(0).getId());
        assertNotNull(read.getReadAt());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> notificationService.markAsRead(sender.getId(), notifications.get(0).getId()));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }

    @Test
    @DisplayName("Event yang sama diputar ulang tidak membuat notifikasi ganda (idempotent)")
    void duplicateEvent_shouldNotCreateDuplicateNotification() {
        UserEntity receiver = newUserWithWallet();
        TransactionCompletedEvent event = new TransactionCompletedEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "TRANSFER",
                UUID.randomUUID(),
                receiver.getId(),
                new BigDecimal("15000.00"),
                Instant.now());

        notificationEventListener.onTransactionCompleted(event);
        notificationEventListener.onTransactionCompleted(event);

        List<NotificationResponse> notifications = notificationService.getMyNotifications(receiver.getId());
        assertEquals(1, notifications.size());
    }

    @Test
    @DisplayName("TransactionReversedEvent menghasilkan 1 notifikasi REVERSAL yang idempotent")
    void reversedEvent_shouldCreateOneReversalNotificationIdempotently() {
        UserEntity user = newUserWithWallet();
        TransactionReversedEvent event = new TransactionReversedEvent(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                user.getId(),
                "TRANSFER",
                new BigDecimal("30000.00"),
                "salah kirim",
                Instant.now());

        notificationEventListener.onTransactionReversed(event);
        notificationEventListener.onTransactionReversed(event);

        List<NotificationResponse> notifications = notificationService.getMyNotifications(user.getId());
        assertEquals(1, notifications.size());
        assertEquals("REVERSAL", notifications.get(0).getType());
    }
}
