package com.ikhsan.sakuin.transaction.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.ledger.service.ILedger;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.ReverseRequest;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.TransferRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.dto.res.TransactionResponse;
import com.ikhsan.sakuin.transaction.repo.TransactionRepository;
import com.ikhsan.sakuin.user.entity.UserEntity;

class TransactionReverseIntegrationTest extends PostgresTestBase {

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private ILedger ledger;

    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    @Transactional
    @DisplayName("Reverse transfer mengembalikan saldo pengirim & penerima, cocok ledger, status asal REVERSED")
    void reverseTransfer_shouldRestoreBalancesAndMarkOriginalReversed() {
        UserEntity sender = fundedUser(new BigDecimal("100000.00"));
        UserEntity receiver = newUserWithWallet();

        TransferRequest transferReq = new TransferRequest();
        transferReq.setReceiverUsername(receiver.getUsername());
        transferReq.setAmount(new BigDecimal("30000.00"));
        TransactionResponse original = transactionService.transfer(sender.getId(), transferReq);

        TransactionResponse reversal = transactionService.reverse(UUID.randomUUID(), original.getId(), new ReverseRequest("salah kirim"));

        assertEquals("TRANSFER", reversal.getType());
        assertEquals("SUCCESS", reversal.getStatus());
        assertEquals(original.getId(), reversal.getReversalOf());
        assertEquals(TransactionStatus.REVERSED,
                transactionRepository.findById(original.getId()).orElseThrow().getStatus());

        UUID senderWallet = walletService.getWalletByUserId(sender.getId()).getId();
        UUID receiverWallet = walletService.getWalletByUserId(receiver.getId()).getId();

        assertEquals(0, balanceOf(sender).compareTo(new BigDecimal("100000.00")));
        assertEquals(0, balanceOf(receiver).compareTo(BigDecimal.ZERO));
        assertEquals(0, ledger.balanceOf(senderWallet).compareTo(new BigDecimal("100000.00")));
        assertEquals(0, ledger.balanceOf(receiverWallet).compareTo(BigDecimal.ZERO));
    }

    @Test
    @Transactional
    @DisplayName("Reverse withdraw mengembalikan saldo user dan cocok ledger")
    void reverseWithdraw_shouldRestoreUserBalance() {
        UserEntity user = fundedUser(new BigDecimal("100000.00"));
        WithdrawRequest withdrawReq = new WithdrawRequest(new BigDecimal("25000.00"), "tarik");
        TransactionResponse original = transactionService.withdraw(user.getId(), withdrawReq);

        TransactionResponse reversal = transactionService.reverse(UUID.randomUUID(), original.getId(), new ReverseRequest("gagal di bank"));

        assertEquals("WITHDRAW", reversal.getType());
        assertEquals("SUCCESS", reversal.getStatus());
        assertEquals(original.getId(), reversal.getReversalOf());
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("100000.00")));
        assertEquals(0, ledger.balanceOf(walletService.getWalletByUserId(user.getId()).getId())
                .compareTo(new BigDecimal("100000.00")));
    }

    @Test
    @Transactional
    @DisplayName("Reversal kedua pada transaksi yang sama ditolak 409 Conflict")
    void reverse_shouldThrowConflict_whenAlreadyReversed() {
        UserEntity user = fundedUser(new BigDecimal("50000.00"));
        WithdrawRequest withdrawReq = new WithdrawRequest(new BigDecimal("10000.00"), "tarik");
        TransactionResponse original = transactionService.withdraw(user.getId(), withdrawReq);

        transactionService.reverse(UUID.randomUUID(), original.getId(), new ReverseRequest("pertama"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.reverse(UUID.randomUUID(), original.getId(), new ReverseRequest("kedua")));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    @Transactional
    @DisplayName("Reverse ditolak 409 jika saldo penerima tidak cukup untuk ditarik balik")
    void reverse_shouldThrowConflict_whenReceiverBalanceInsufficient() {
        UserEntity sender = fundedUser(new BigDecimal("100000.00"));
        UserEntity receiver = newUserWithWallet();

        TransferRequest transferReq = new TransferRequest();
        transferReq.setReceiverUsername(receiver.getUsername());
        transferReq.setAmount(new BigDecimal("30000.00"));
        TransactionResponse original = transactionService.transfer(sender.getId(), transferReq);

        transactionService.withdraw(receiver.getId(), new WithdrawRequest(new BigDecimal("20000.00"), "dipakai"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.reverse(UUID.randomUUID(), original.getId(), new ReverseRequest("coba balik")));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertEquals(TransactionStatus.SUCCESS,
                transactionRepository.findById(original.getId()).orElseThrow().getStatus());
    }

    @Test
    @Transactional
    void reverse_shouldThrowNotFound_whenTransactionMissing() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.reverse(UUID.randomUUID(), UUID.randomUUID(), new ReverseRequest("tidak ada")));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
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
