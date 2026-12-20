package com.ikhsan.sakuin.ledger.dto.res;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.ikhsan.sakuin.enumerate.EntryDirection;

public record StatementLedgerEntry(
        UUID transactionId,
        String type,
        EntryDirection direction,
        BigDecimal amount,
        Instant createdAt) {
}
