package com.ikhsan.securepaywallet.transaction.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.securepaywallet.enumerate.IdempotencyStatus;
import com.ikhsan.securepaywallet.ledger.service.ILedger;
import com.ikhsan.securepaywallet.support.PostgresTestBase;
import com.ikhsan.securepaywallet.transaction.dto.req.TopupRequest;
import com.ikhsan.securepaywallet.transaction.dto.req.WithdrawRequest;
import com.ikhsan.securepaywallet.transaction.entity.IdempotencyKeyEntity;
import com.ikhsan.securepaywallet.transaction.repo.IdempotencyKeyRepository;
import com.ikhsan.securepaywallet.transaction.service.IdempotencyService.IdempotentResult;
import com.ikhsan.securepaywallet.user.entity.UserEntity;

class IdempotencyIntegrationTest extends PostgresTestBase {

    @Autowired
    private IdempotencyService idempotencyService;

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private ILedger ledger;

    @Autowired
    private IdempotencyKeyRepository idempotencyKeyRepository;

    @Test
    @DisplayName("Retry dengan key dan body sama mengembalikan respons tersimpan dan saldo berubah sekali")
    void retryWithSameKeyAndBody_shouldReplayWithoutDoubleEffect() {
        UserEntity user = newUserWithWallet();
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();
        String key = "topup-retry-" + UUID.randomUUID().toString().substring(0, 8);
        TopupRequest request = topupRequest(new BigDecimal("50000.00"));

        IdempotentResult first = idempotencyService.execute(user.getId(), key, "TOPUP", request,
                () -> transactionService.topUp(user.getId(), request));
        IdempotentResult replay = idempotencyService.execute(user.getId(), key, "TOPUP", request,
                () -> transactionService.topUp(user.getId(), request));

        assertFalse(first.replayed());
        assertTrue(replay.replayed());
        assertEquals(first.statusCode(), replay.statusCode());
        assertEquals(first.body().getId(), replay.body().getId());
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("50000.00")));
        assertEquals(0, ledger.balanceOf(walletId).compareTo(new BigDecimal("50000.00")));
    }

    @Test
    @DisplayName("Key sama dengan body berbeda ditolak 422 Unprocessable Entity")
    void sameKeyWithDifferentBody_shouldThrowUnprocessableEntity() {
        UserEntity user = newUserWithWallet();
        String key = "topup-diff-" + UUID.randomUUID().toString().substring(0, 8);
        TopupRequest firstReq = topupRequest(new BigDecimal("50000.00"));
        TopupRequest secondReq = topupRequest(new BigDecimal("75000.00"));

        idempotencyService.execute(user.getId(), key, "TOPUP", firstReq,
                () -> transactionService.topUp(user.getId(), firstReq));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> idempotencyService.execute(user.getId(), key, "TOPUP", secondReq,
                        () -> transactionService.topUp(user.getId(), secondReq)));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("50000.00")));
    }

    @Test
    @DisplayName("Key sama lintas operasi (TOPUP lalu WITHDRAW) dengan nominal sama tetap ditolak 422")
    void sameKeyAcrossDifferentOperations_shouldThrowUnprocessableEntity() {
        UserEntity user = newUserWithWallet();
        String key = "cross-op-" + UUID.randomUUID().toString().substring(0, 8);
        TopupRequest topup = topupRequest(new BigDecimal("50000.00"));
        WithdrawRequest withdraw = withdrawRequest(new BigDecimal("50000.00"));

        idempotencyService.execute(user.getId(), key, "TOPUP", topup,
                () -> transactionService.topUp(user.getId(), topup));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> idempotencyService.execute(user.getId(), key, "WITHDRAW", withdraw,
                        () -> transactionService.withdraw(user.getId(), withdraw)));

        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, ex.getStatusCode());
    }

    @Test
    @DisplayName("Key sama milik user berbeda keduanya tetap sukses (unik per user_id + key)")
    void sameKeyForDifferentUsers_shouldBothSucceed() {
        UserEntity userA = newUserWithWallet();
        UserEntity userB = newUserWithWallet();
        String sharedKey = "shared-key-" + UUID.randomUUID().toString().substring(0, 8);
        TopupRequest request = topupRequest(new BigDecimal("10000.00"));

        IdempotentResult resA = idempotencyService.execute(userA.getId(), sharedKey, "TOPUP", request,
                () -> transactionService.topUp(userA.getId(), request));
        IdempotentResult resB = idempotencyService.execute(userB.getId(), sharedKey, "TOPUP", request,
                () -> transactionService.topUp(userB.getId(), request));

        assertFalse(resA.replayed());
        assertFalse(resB.replayed());
        assertEquals(0, balanceOf(userA).compareTo(new BigDecimal("10000.00")));
        assertEquals(0, balanceOf(userB).compareTo(new BigDecimal("10000.00")));
    }

    @Test
    @DisplayName("Key yang masih berstatus IN_PROGRESS mengembalikan 409 Conflict")
    void keyInProgress_shouldThrowConflict() {
        UserEntity user = newUserWithWallet();
        String key = "in-prog-" + UUID.randomUUID().toString().substring(0, 8);
        TopupRequest request = topupRequest(new BigDecimal("10000.00"));

        // Seed baris IN_PROGRESS langsung untuk simulasi request yang masih berjalan
        IdempotencyKeyEntity inProgress = new IdempotencyKeyEntity();
        inProgress.setUserId(user.getId());
        inProgress.setKey(key);
        inProgress.setRequestHash(hashOf(user, key, request));
        inProgress.setStatus(IdempotencyStatus.IN_PROGRESS);
        inProgress.setCreatedAt(Instant.now());
        idempotencyKeyRepository.saveAndFlush(inProgress);

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> idempotencyService.execute(user.getId(), key, "TOPUP", request,
                        () -> transactionService.topUp(user.getId(), request)));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
    }

    @Test
    @DisplayName("Operasi gagal (saldo kurang) ikut rollback record idempotency agar tidak nyangkut")
    void failedBusinessAction_shouldRollbackIdempotencyRecord() {
        UserEntity user = newUserWithWallet();
        String key = "fail-wd-" + UUID.randomUUID().toString().substring(0, 8);
        WithdrawRequest withdraw = withdrawRequest(new BigDecimal("50000.00"));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> idempotencyService.execute(user.getId(), key, "WITHDRAW", withdraw,
                        () -> transactionService.withdraw(user.getId(), withdraw)));

        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        assertTrue(idempotencyKeyRepository.findByUserIdAndKey(user.getId(), key).isEmpty());
    }

    @Test
    @DisplayName("20 request paralel identik dengan key sama hanya memotong saldo tepat 1 kali")
    void concurrentIdenticalRequests_shouldExecuteExactlyOnce() throws Exception {
        UserEntity user = newUserWithWallet();
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();
        transactionService.topUp(user.getId(), topupRequest(new BigDecimal("100000.00")));

        String key = "race-wd-" + UUID.randomUUID().toString().substring(0, 8);
        WithdrawRequest request = withdrawRequest(new BigDecimal("25000.00"));

        int workers = 20;
        CountDownLatch start = new CountDownLatch(1);
        List<UUID> returnedTxIds = Collections.synchronizedList(new ArrayList<>());
        List<String> failures = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(workers);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < workers; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    IdempotentResult result = idempotencyService.execute(user.getId(), key, "WITHDRAW", request,
                            () -> transactionService.withdraw(user.getId(), request));
                    returnedTxIds.add(result.body().getId());
                } catch (Exception e) {
                    failures.add(e.getClass().getSimpleName() + ": " + e.getMessage());
                }
                return null;
            }));
        }

        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(60, TimeUnit.SECONDS));
        for (Future<?> f : futures) {
            f.get();
        }

        assertTrue(failures.isEmpty(), "ada kegagalan tak terduga: " + failures);
        assertEquals(workers, returnedTxIds.size());
        Set<UUID> uniqueTxIds = new HashSet<>(returnedTxIds);
        assertEquals(1, uniqueTxIds.size(), "harus menghasilkan tepat 1 transaksi, dapat: " + uniqueTxIds);
        assertEquals(0, balanceOf(user).compareTo(new BigDecimal("75000.00")));
        assertEquals(0, ledger.balanceOf(walletId).compareTo(new BigDecimal("75000.00")));
    }

    private String hashOf(UserEntity user, String ignoredKey, TopupRequest request) {
        String probeKey = "probe-" + UUID.randomUUID().toString().substring(0, 8);
        idempotencyService.execute(user.getId(), probeKey, "TOPUP", request,
                () -> transactionService.topUp(user.getId(), request));
        return idempotencyKeyRepository.findByUserIdAndKey(user.getId(), probeKey).orElseThrow().getRequestHash();
    }

    private TopupRequest topupRequest(BigDecimal amount) {
        TopupRequest req = new TopupRequest();
        req.setAmount(amount);
        req.setDescription("idempotency test");
        return req;
    }

    private WithdrawRequest withdrawRequest(BigDecimal amount) {
        WithdrawRequest req = new WithdrawRequest();
        req.setAmount(amount);
        req.setDescription("idempotency test");
        return req;
    }

    private BigDecimal balanceOf(UserEntity user) {
        return walletService.getWalletByUserId(user.getId()).getBalance();
    }
}
