package com.ikhsan.securepaywallet.ledger.dto.res;

import java.math.BigDecimal;
import java.util.UUID;

import com.ikhsan.securepaywallet.enumerate.EntryDirection;

public record PostedEntry(UUID accountId, UUID walletId, EntryDirection direction, BigDecimal amount) {
}
