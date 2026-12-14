package com.ikhsan.sakuin.ledger.dto.res;

import java.math.BigDecimal;
import java.util.UUID;

import com.ikhsan.sakuin.enumerate.EntryDirection;

public record PostedEntry(UUID accountId, UUID walletId, EntryDirection direction, BigDecimal amount) {
}
