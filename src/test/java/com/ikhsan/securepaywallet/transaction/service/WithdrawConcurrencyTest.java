package com.ikhsan.securepaywallet.transaction.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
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
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.securepaywallet.ledger.service.ILedger;
import com.ikhsan.securepaywallet.support.PostgresTestBase;
import com.ikhsan.securepaywallet.transaction.dto.req.TopupRequest;
import com.ikhsan.securepaywallet.transaction.dto.req.WithdrawRequest;
import com.ikhsan.securepaywallet.user.entity.UserEntity;

class WithdrawConcurrencyTest extends PostgresTestBase {

    private static final int ATTEMPTS = 50;
    private static final int THREADS = 16;
    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("100000.00");
    private static final BigDecimal WITHDRAW_AMOUNT = new BigDecimal("10000.00");
    private static final int EXPECTED_SUCCEEDED = 10;

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private ILedger ledger;

    @Test
    @DisplayName("50 withdraw paralel dari saldo terbatas: berhasil persis sebanyak saldo mengizinkan, tanpa saldo minus")
    void concurrentWithdraws_shouldSucceedExactlyAsBalanceAllows() throws Exception {
        UserEntity user = newUserWithWallet();
        topUp(user, INITIAL_BALANCE);
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();

        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger conflictRejected = new AtomicInteger();
        List<String> unexpectedFailures = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < ATTEMPTS; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    transactionService.withdraw(user.getId(), withdrawRequest(WITHDRAW_AMOUNT));
                    succeeded.incrementAndGet();
                } catch (ResponseStatusException e) {
                    if (e.getStatusCode().value() == HttpStatus.CONFLICT.value()) {
                        conflictRejected.incrementAndGet();
                    } else {
                        unexpectedFailures.add(e.getStatusCode() + ": " + e.getMessage());
                    }
                } catch (Exception e) {
                    unexpectedFailures.add(e.getClass().getSimpleName() + ": " + e.getMessage());
                }
                return null;
            }));
        }

        long startedAt = System.currentTimeMillis();
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(120, TimeUnit.SECONDS), "masih ada thread yang belum selesai");
        long elapsed = System.currentTimeMillis() - startedAt;

        for (Future<?> future : futures) {
            future.get();
        }

        BigDecimal snapshotAfter = balanceOf(user);
        BigDecimal ledgerAfter = ledger.balanceOf(walletId);
        String diag = "succeeded=" + succeeded.get() + " rejected409=" + conflictRejected.get()
                + " snapshot=" + snapshotAfter + " ledger=" + ledgerAfter;

        assertTrue(unexpectedFailures.isEmpty(),
                "ada error tak terduga (" + unexpectedFailures.size() + "): " + unexpectedFailures);
        assertEquals(EXPECTED_SUCCEEDED, succeeded.get(), "jumlah withdraw sukses salah | " + diag);
        assertEquals(ATTEMPTS - EXPECTED_SUCCEEDED, conflictRejected.get(), "jumlah penolakan 409 salah | " + diag);
        assertEquals(0, snapshotAfter.compareTo(BigDecimal.ZERO), "saldo akhir harus 0 | " + diag);
        assertEquals(0, snapshotAfter.compareTo(ledgerAfter), "snapshot != ledger | " + diag);

        System.out.println("PARALEL WITHDRAW: " + ATTEMPTS + " percobaan dalam " + elapsed + " ms | " + diag);
    }

    private void topUp(UserEntity user, BigDecimal amount) {
        TopupRequest request = new TopupRequest();
        request.setAmount(amount);
        transactionService.topUp(user.getId(), request);
    }

    private WithdrawRequest withdrawRequest(BigDecimal amount) {
        WithdrawRequest request = new WithdrawRequest();
        request.setAmount(amount);
        request.setDescription("parallel withdraw test");
        return request;
    }

    private BigDecimal balanceOf(UserEntity user) {
        return walletService.getWalletByUserId(user.getId()).getBalance();
    }
}
