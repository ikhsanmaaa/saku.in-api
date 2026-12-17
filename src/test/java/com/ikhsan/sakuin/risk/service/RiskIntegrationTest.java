package com.ikhsan.sakuin.risk.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.ledger.service.ILedger;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.repo.TransactionRepository;
import com.ikhsan.sakuin.transaction.service.ITransaction;
import com.ikhsan.sakuin.user.entity.UserEntity;

@TestPropertySource(properties = {
        "risk.max-amount=50000",
        "risk.daily-limit=100000",
        "risk.velocity.max-count=3",
        "risk.velocity.window-minutes=1"
})
class RiskIntegrationTest extends PostgresTestBase {

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private ILedger ledger;

    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    @DisplayName("Transaksi melebihi max-amount ditolak 422, saldo utuh, dan dicatat FAILED untuk audit")
    void withdraw_shouldDeny422AndRecordFailed_whenExceedingMaxAmount() {
        UserEntity user = fundedUser(new BigDecimal("200000.00"));
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("60000.00"), "besar")));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
        assertTrue(ex.getReason().contains("AMOUNT_LIMIT"));
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("200000.00")));
        assertEquals(0, ledger.balanceOf(walletId).compareTo(new BigDecimal("200000.00")));
        assertEquals(1, transactionRepository.countBySenderWalletIdAndStatus(walletId, TransactionStatus.FAILED));
    }

    @Test
    @DisplayName("Transaksi melebihi daily-limit ditolak 422, saldo utuh, dan dicatat FAILED")
    void withdraw_shouldDeny422AndRecordFailed_whenExceedingDailyLimit() {
        UserEntity user = fundedUser(new BigDecimal("200000.00"));
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();

        transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("50000.00"), "1"));
        transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("40000.00"), "2"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("20000.00"), "3")));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
        assertTrue(ex.getReason().contains("DAILY_LIMIT"));
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("110000.00")));
        assertEquals(0, ledger.balanceOf(walletId).compareTo(new BigDecimal("110000.00")));
        assertEquals(1, transactionRepository.countBySenderWalletIdAndStatus(walletId, TransactionStatus.FAILED));
    }

    @Test
    @DisplayName("Transaksi melebihi velocity ditolak 422 dan dicatat FAILED")
    void withdraw_shouldDeny422_whenExceedingVelocity() {
        UserEntity user = fundedUser(new BigDecimal("200000.00"));
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();

        transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("10000.00"), "1"));
        transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("10000.00"), "2"));
        transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("10000.00"), "3"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("10000.00"), "4")));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
        assertTrue(ex.getReason().contains("VELOCITY"));
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("170000.00")));
        assertEquals(1, transactionRepository.countBySenderWalletIdAndStatus(walletId, TransactionStatus.FAILED));
    }

    private UserEntity fundedUser(BigDecimal amount) {
        UserEntity user = newUserWithWallet();
        TopupRequest topup = new TopupRequest();
        topup.setAmount(amount);
        transactionService.topUp(user.getId(), topup);
        return user;
    }

    private BigDecimal balanceOf(UserEntity user) {
        return walletService.getWalletByUserId(user.getId()).getBalance();
    }
}
