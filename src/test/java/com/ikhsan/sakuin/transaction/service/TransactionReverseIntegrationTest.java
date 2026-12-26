package com.ikhsan.sakuin.transaction.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.enumerate.TransactionStatus;
import com.ikhsan.sakuin.ledger.service.ILedger;
import com.ikhsan.sakuin.notification.dto.res.NotificationResponse;
import com.ikhsan.sakuin.notification.service.INotification;
import com.ikhsan.sakuin.outbox.service.OutboxPublisher;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.ReverseRequest;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.TransferRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.dto.res.TransactionHistoryResponse;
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

    @Autowired
    private OutboxPublisher outboxPublisher;

    @Autowired
    private INotification notificationService;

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

    @Test
    @Transactional
    @DisplayName("BE-002: Reverse atas transaksi reversal ditolak 409 Conflict")
    void reverseOfReversal_shouldThrowConflict() {
        UserEntity sender = fundedUser(new BigDecimal("100000.00"));
        UserEntity receiver = newUserWithWallet();

        TransferRequest transferReq = new TransferRequest();
        transferReq.setReceiverUsername(receiver.getUsername());
        transferReq.setAmount(new BigDecimal("20000.00"));
        TransactionResponse original = transactionService.transfer(sender.getId(), transferReq);

        TransactionResponse reversal = transactionService.reverse(
                UUID.randomUUID(), original.getId(), new ReverseRequest("koreksi pertama"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> transactionService.reverse(UUID.randomUUID(), reversal.getId(), new ReverseRequest("reverse lagi")));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    @DisplayName("BE-002: Baris reversal muncul di riwayat/detail kedua pihak dan notifikasi dikirim ke pengirim & penerima")
    void reverseTransfer_shouldAppearInBothUsersHistoryAndNotifyBothParties() {
        UserEntity sender = fundedUser(new BigDecimal("100000.00"));
        UserEntity receiver = newUserWithWallet();

        TransferRequest transferReq = new TransferRequest();
        transferReq.setReceiverUsername(receiver.getUsername());
        transferReq.setAmount(new BigDecimal("30000.00"));
        TransactionResponse original = transactionService.transfer(sender.getId(), transferReq);

        TransactionResponse reversal = transactionService.reverse(
                UUID.randomUUID(), original.getId(), new ReverseRequest("salah kirim"));

        TransactionResponse senderDetail = transactionService.getById(sender.getId(), reversal.getId());
        assertEquals("CREDIT", senderDetail.getDirection());
        assertEquals(original.getId(), senderDetail.getReversalOf());

        TransactionResponse receiverDetail = transactionService.getById(receiver.getId(), reversal.getId());
        assertEquals("DEBIT", receiverDetail.getDirection());
        assertEquals(original.getId(), receiverDetail.getReversalOf());

        TransactionHistoryResponse senderHistory = transactionService.getHistory(sender.getId(), 20, null, null, null);
        assertTrue(senderHistory.items().stream().anyMatch(tx -> reversal.getId().equals(tx.getId())));

        TransactionHistoryResponse receiverHistory = transactionService.getHistory(receiver.getId(), 20, null, null, null);
        assertTrue(receiverHistory.items().stream().anyMatch(tx -> reversal.getId().equals(tx.getId())));

        while (outboxPublisher.publishPendingBatch() > 0) {
            // drain outbox
        }

        List<NotificationResponse> senderNotifs = notificationService.getMyNotifications(sender.getId());
        List<NotificationResponse> receiverNotifs = notificationService.getMyNotifications(receiver.getId());
        assertTrue(senderNotifs.stream().anyMatch(n -> "REVERSAL".equals(n.getType())),
                "pengirim harus menerima notifikasi REVERSAL");
        assertTrue(receiverNotifs.stream().anyMatch(n -> "REVERSAL".equals(n.getType())),
                "penerima harus menerima notifikasi REVERSAL");
    }

    @Test
    @DisplayName("BE-002: Dua admin race reverse transaksi yang sama -> tepat 1 sukses dan 1 ditolak 409 Conflict")
    void concurrentReverse_shouldAllowExactlyOneAndRejectOtherWithConflict() throws Exception {
        UserEntity user = fundedUser(new BigDecimal("100000.00"));
        TransactionResponse original = transactionService.withdraw(
                user.getId(), new WithdrawRequest(new BigDecimal("20000.00"), "tarik"));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        Runnable task = () -> {
            try {
                start.await();
                transactionService.reverse(UUID.randomUUID(), original.getId(), new ReverseRequest("race"));
                succeeded.incrementAndGet();
            } catch (ResponseStatusException ex) {
                if (ex.getStatusCode() == HttpStatus.CONFLICT) {
                    conflicts.incrementAndGet();
                } else {
                    throw ex;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        };

        Future<?> f1 = pool.submit(task);
        Future<?> f2 = pool.submit(task);
        start.countDown();
        f1.get(15, TimeUnit.SECONDS);
        f2.get(15, TimeUnit.SECONDS);
        pool.shutdown();

        assertEquals(1, succeeded.get());
        assertEquals(1, conflicts.get());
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
