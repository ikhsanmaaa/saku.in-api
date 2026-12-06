package com.ikhsan.securepaywallet.transaction.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.securepaywallet.enumerate.WalletStatus;
import com.ikhsan.securepaywallet.ledger.service.ILedger;
import com.ikhsan.securepaywallet.support.PostgresTestBase;
import com.ikhsan.securepaywallet.transaction.dto.req.TopupRequest;
import com.ikhsan.securepaywallet.transaction.dto.req.WithdrawRequest;
import com.ikhsan.securepaywallet.transaction.dto.res.TransactionResponse;
import com.ikhsan.securepaywallet.user.entity.UserEntity;
import com.ikhsan.securepaywallet.wallet.repo.WalletRepository;

class TransactionWithdrawIntegrationTest extends PostgresTestBase {

    private static final BigDecimal START_BALANCE = new BigDecimal("100000.00");

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private ILedger ledger;

    @Autowired
    private WalletRepository walletRepository;

    @Test
    @Transactional
    @DisplayName("Withdraw mengurangi saldo snapshot dan cocok dengan saldo ledger")
    void withdraw_shouldDecreaseBalanceAndMatchLedger() {
        UserEntity user = fundedUser(START_BALANCE);

        BigDecimal amount = new BigDecimal("25000.00");
        TransactionResponse response = transactionService.withdraw(user.getId(), withdrawRequest(amount));

        assertEquals("WITHDRAW", response.getType());
        assertEquals("SUCCESS", response.getStatus());
        assertTrue(response.getReferenceNumber().startsWith("WITHDRAW-"));
        assertEquals(0, response.getAmount().compareTo(amount));
        assertEquals(0, response.getFee().compareTo(BigDecimal.ZERO));

        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();
        BigDecimal expected = new BigDecimal("75000.00");

        assertEquals(0, balanceOf(user).compareTo(expected), "snapshot saldo salah");
        assertEquals(0, ledger.balanceOf(walletId).compareTo(expected), "saldo ledger tidak cocok snapshot");
    }

    @Test
    @Transactional
    void withdraw_shouldThrowConflict_whenBalanceNotEnough() {
        UserEntity user = fundedUser(new BigDecimal("10000.00"));
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> transactionService.withdraw(user.getId(), withdrawRequest(new BigDecimal("25000.00"))));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("10000.00")));
        assertEquals(0, ledger.balanceOf(walletId).compareTo(new BigDecimal("10000.00")));
    }

    @Test
    @Transactional
    void withdraw_shouldThrowConflict_whenWalletNotActive() {
        UserEntity user = fundedUser(START_BALANCE);
        walletRepository.findByUserId(user.getId()).orElseThrow().setStatus(WalletStatus.BLOCKED);

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> transactionService.withdraw(user.getId(), withdrawRequest(new BigDecimal("10000.00"))));

        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
        assertEquals(0, balanceOf(user).compareTo(START_BALANCE));
    }

    @Test
    @Transactional
    void withdraw_shouldThrowBadRequest_whenAmountNotPositive() {
        UserEntity user = fundedUser(START_BALANCE);

        assertThrows(IllegalArgumentException.class,
                () -> transactionService.withdraw(user.getId(), withdrawRequest(BigDecimal.ZERO)));
    }

    private UserEntity fundedUser(BigDecimal amount) {
        UserEntity user = newUserWithWallet();
        if (amount.signum() > 0) {
            TopupRequest topup = new TopupRequest();
            topup.setAmount(amount);
            transactionService.topUp(user.getId(), topup);
        }
        return user;
    }

    private BigDecimal balanceOf(UserEntity user) {
        return walletService.getWalletByUserId(user.getId()).getBalance();
    }

    private WithdrawRequest withdrawRequest(BigDecimal amount) {
        WithdrawRequest request = new WithdrawRequest();
        request.setAmount(amount);
        request.setDescription("withdraw integration test");
        return request;
    }
}
