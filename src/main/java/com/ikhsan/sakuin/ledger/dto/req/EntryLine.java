package com.ikhsan.sakuin.ledger.dto.req;

import java.math.BigDecimal;
import java.util.UUID;

import com.ikhsan.sakuin.enumerate.EntryDirection;

public record EntryLine(UUID accountId, EntryDirection direction, BigDecimal amount) {
}
