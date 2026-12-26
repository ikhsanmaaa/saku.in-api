package com.ikhsan.sakuin.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Instant;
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

import com.ikhsan.sakuin.auth.dto.req.RefreshTokenRequest;
import com.ikhsan.sakuin.auth.dto.res.TokenResponse;
import com.ikhsan.sakuin.auth.security.JwtService;
import com.ikhsan.sakuin.auth.session.entity.SessionEntity;
import com.ikhsan.sakuin.auth.session.entity.SessionRepository;
import com.ikhsan.sakuin.auth.session.service.SessionService;
import com.ikhsan.sakuin.support.PostgresTestBase;
import com.ikhsan.sakuin.user.entity.UserEntity;

class AuthRefreshConcurrencyIntegrationTest extends PostgresTestBase {

    @Autowired
    private IAuth authService;

    @Autowired
    private SessionService sessionService;

    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private JwtService jwtService;

    @Test
    @DisplayName("BE-005: Race 2 refresh paralel dengan token sama -> tepat 1 sukses, 1 ditolak 401, dan expiresAt tidak diperpanjang")
    void concurrentRefresh_shouldAllowOnlyOneAndPreserveAbsoluteExpiresAt() throws Exception {
        UserEntity user = newUserWithWallet();
        SessionEntity initialSession = sessionService.createSession(user);
        Instant originalExpiresAt = initialSession.getExpiresAt();
        String refreshToken = jwtService.generateRefreshToken(user.getId(), initialSession.getId());

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger unauthorized = new AtomicInteger();
        final String[] rotatedRefreshToken = new String[1];

        Runnable task = () -> {
            try {
                start.await();
                RefreshTokenRequest req = new RefreshTokenRequest();
                req.setRefreshToken(refreshToken);
                TokenResponse res = authService.refresh(req);
                rotatedRefreshToken[0] = res.getRefreshToken();
                succeeded.incrementAndGet();
            } catch (ResponseStatusException ex) {
                if (ex.getStatusCode() == HttpStatus.UNAUTHORIZED) {
                    unauthorized.incrementAndGet();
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

        assertEquals(1, succeeded.get(), "hanya tepat 1 request refresh yang boleh berhasil");
        assertEquals(1, unauthorized.get(), "request paralel kedua harus ditolak 401");

        UUID rotatedSessionId = UUID.fromString(jwtService.extractSessionId(rotatedRefreshToken[0]));
        SessionEntity rotatedSession = sessionRepository.findById(rotatedSessionId).orElseThrow();
        assertEquals(originalExpiresAt, rotatedSession.getExpiresAt(),
                "absolute timeout 1 jam tidak boleh diperpanjang saat refresh");
    }
}
