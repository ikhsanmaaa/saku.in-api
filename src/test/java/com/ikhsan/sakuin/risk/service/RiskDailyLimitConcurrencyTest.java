package com.ikhsan.sakuin.risk.service;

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
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import com.ikhsan.sakuin.ledger.service.ILedger;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.transaction.dto.req.TopupRequest;
import com.ikhsan.sakuin.transaction.dto.req.WithdrawRequest;
import com.ikhsan.sakuin.transaction.service.ITransaction;
import com.ikhsan.sakuin.user.entity.UserEntity;

@TestPropertySource(properties = {
        "risk.max-amount=25000",
        "risk.daily-limit=50000",
        "risk.velocity.max-count=100",
        "risk.velocity.window-minutes=1"
})
class RiskDailyLimitConcurrencyTest extends PostgresTestBase {

    @Autowired
    private ITransaction transactionService;

    @Autowired
    private ILedger ledger;

    @Test
    @DisplayName("10 withdraw paralel @ 25.000 dengan daily-limit 50.000: tepat 2 lolos, 8 ditolak 422")
    void concurrentWithdraws_shouldNotBypassDailyLimit() throws Exception {
        UserEntity user = newUserWithWallet();
        TopupRequest topup = new TopupRequest();
        topup.setAmount(new BigDecimal("500000.00"));
        transactionService.topUp(user.getId(), topup);
        UUID walletId = walletService.getWalletByUserId(user.getId()).getId();

        int attempts = 10;
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger denied422 = new AtomicInteger();
        List<String> unexpected = Collections.synchronizedList(new ArrayList<>());
        ExecutorService pool = Executors.newFixedThreadPool(attempts);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < attempts; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                try {
                    transactionService.withdraw(user.getId(), new WithdrawRequest(new BigDecimal("25000.00"), "race"));
                    succeeded.incrementAndGet();
                } catch (ResponseStatusException e) {
                    if (e.getStatusCode().value() == HttpStatus.UNPROCESSABLE_ENTITY.value()) {
                        denied422.incrementAndGet();
                    } else {
                        unexpected.add(e.getStatusCode() + ": " + e.getMessage());
                    }
                } catch (Exception e) {
                    unexpected.add(e.getClass().getSimpleName() + ": " + e.getMessage());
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

        assertTrue(unexpected.isEmpty(), "error tak terduga: " + unexpected);
        assertEquals(2, succeeded.get());
        assertEquals(8, denied422.get());
        assertEquals(0, walletService.getWalletByUserId(user.getId()).getBalance().compareTo(new BigDecimal("450000.00")));
        assertEquals(0, ledger.balanceOf(walletId).compareTo(new BigDecimal("450000.00")));
    }
}
