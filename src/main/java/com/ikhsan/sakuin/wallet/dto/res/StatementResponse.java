package com.ikhsan.sakuin.wallet.dto.res;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StatementResponse(
        BigDecimal openingBalance,
        BigDecimal closingBalance,
        BigDecimal totalCredit,
        BigDecimal totalDebit,
        List<StatementEntry> entries) {

    public record StatementEntry(
            UUID transactionId,
            String type,
            String direction,
            BigDecimal amount,
            BigDecimal balanceAfter,
            Instant createdAt) {
    }
}
