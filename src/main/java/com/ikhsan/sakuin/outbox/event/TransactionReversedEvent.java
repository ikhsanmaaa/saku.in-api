package com.ikhsan.sakuin.outbox.event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record TransactionReversedEvent(
        UUID eventId,
        UUID transactionId,
        UUID originalTransactionId,
        UUID targetUserId,
        String type,
        BigDecimal amount,
        String reason,
        Instant occurredAt) {
}
