package com.ikhsan.sakuin.outbox.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionCompletedEvent(UUID eventId,
        UUID transactionId,
        String type,
        UUID senderUserId, // null saat TOPUP
        UUID receiverUserId, // null saat WITHDRAW
        BigDecimal amount,
        Instant occurredAt) {

}
