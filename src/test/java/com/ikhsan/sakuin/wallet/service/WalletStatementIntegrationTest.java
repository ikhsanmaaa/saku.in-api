package com.ikhsan.sakuin.wallet.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.service.ITransaction;
import com.ikhsan.sakuin.user.entity.UserEntity;
import com.ikhsan.sakuin.wallet.dto.res.StatementResponse;

class WalletStatementIntegrationTest extends PostgresTestBase {

    @Autowired
    private ITransaction transactionService;

    @Test
    @DisplayName("Statement mutasi cocok dengan wallet.balance dan menjaga invariant opening + credit - debit = closing")
    void getStatement_shouldMatchClosingBalanceWithWalletBalance() {
        UserEntity user = newUserWithWallet();
        TopupRequest topup = new TopupRequest();
        topup.setAmount(new BigDecimal("100000.00"));
        transactionService.topUp(user.getId(), topup);
        transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("25000.00"), "tarik"));

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Jakarta"));
        StatementResponse statement = walletService.getStatement(user.getId(), today.minusDays(1), today);

        assertEquals(0, statement.openingBalance().compareTo(BigDecimal.ZERO));
        assertEquals(0, statement.totalCredit().compareTo(new BigDecimal("100000.00")));
        assertEquals(0, statement.totalDebit().compareTo(new BigDecimal("25000.00")));
        assertEquals(0, statement.closingBalance().compareTo(new BigDecimal("75000.00")));
        assertEquals(0, statement.closingBalance().compareTo(walletService.getWalletByUserId(user.getId()).getBalance()));
        assertEquals(2, statement.entries().size());
        assertEquals(0, statement.openingBalance().add(statement.totalCredit())
                .subtract(statement.totalDebit()).compareTo(statement.closingBalance()));
    }

    @Test
    @DisplayName("Rentang tanggal invalid (from > to atau > 92 hari) ditolak 400")
    void getStatement_shouldRejectInvalidRange() {
        UserEntity user = newUserWithWallet();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Jakarta"));

        assertThrows(IllegalArgumentException.class,
                () -> walletService.getStatement(user.getId(), today, today.minusDays(1)));
        assertThrows(IllegalArgumentException.class,
                () -> walletService.getStatement(user.getId(), today.minusDays(93), today));
    }
}
