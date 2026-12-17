package com.ikhsan.sakuin.risk.dto;

import java.math.BigDecimal;
import java.util.UUID;

import com.ikhsan.sakuin.enumerate.TransactionType;

public record RiskContext(UUID userId, UUID walletId, TransactionType type, BigDecimal amount, BigDecimal dailySpent,
                long recentCount) {
}
