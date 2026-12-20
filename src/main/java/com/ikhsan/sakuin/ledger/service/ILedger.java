package com.ikhsan.sakuin.ledger.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.ikhsan.sakuin.enumerate.LedgerAccountType;
import com.ikhsan.sakuin.ledger.dto.req.EntryLine;
import com.ikhsan.sakuin.ledger.dto.res.PostedEntry;
import com.ikhsan.sakuin.ledger.dto.res.StatementLedgerEntry;

public interface ILedger {

    void createWalletAccount(UUID walletId);

    UUID walletAccountId(UUID walletId);

    UUID systemAccountId(LedgerAccountType type);

    void post(UUID transactionId, List<EntryLine> lines);

    List<PostedEntry> entriesOf(UUID transactionId);

    BigDecimal balanceOf(UUID walletId);

    BigDecimal balanceBefore(UUID walletId, Instant beforeExclusive);

    List<StatementLedgerEntry> entriesBetween(UUID walletId, Instant fromInclusive, Instant toExclusive);
}
