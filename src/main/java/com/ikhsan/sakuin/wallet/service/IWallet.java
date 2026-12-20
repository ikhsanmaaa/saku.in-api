package com.ikhsan.sakuin.wallet.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.wallet.dto.res.StatementResponse;
import com.ikhsan.sakuin.wallet.dto.res.WalletBalanceResponse;
import com.ikhsan.sakuin.wallet.dto.res.WalletResponse;
import com.ikhsan.sakuin.wallet.dto.res.WalletTransferResponse;
import com.ikhsan.sakuin.wallet.entity.WalletEntity;

public interface IWallet {

    WalletEntity createWallet(UserEntity user);

    WalletResponse getWalletByUserId(UUID userId);

    WalletBalanceResponse increaseBalanceWithLock(UUID userId, BigDecimal amount);

    WalletTransferResponse lockAndTransfer(UUID senderUserId, UUID receiverUserId, BigDecimal amount, BigDecimal fee);

    WalletBalanceResponse decreaseBalanceWithLock(UUID userId, BigDecimal amount, BigDecimal fee);

    void applyBalanceAdjustmentsWithLock(Map<UUID, BigDecimal> walletDeltas);

    StatementResponse getStatement(UUID userId, LocalDate from, LocalDate to);
}
