package com.ikhsan.sakuin.common.filter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RateLimitAndCorrelationFilterTest {

    @Test
    @DisplayName("6 login beruntun dari IP yang sama mengembalikan 429 Too Many Requests pada percobaan ke-6")
    void rateLimit_shouldReturn429OnSixthLoginAttempt() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T02:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(fixedClock, true);

        for (int i = 1; i <= 5; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("10.0.0.1");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertEquals(200, res.getStatus(), "percobaan ke-" + i + " seharusnya lolos");
        }

        MockHttpServletRequest sixthReq = new MockHttpServletRequest("POST", "/api/auth/login");
        sixthReq.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse sixthRes = new MockHttpServletResponse();
        filter.doFilter(sixthReq, sixthRes, new MockFilterChain());

        assertEquals(429, sixthRes.getStatus());
        assertNotNull(sixthRes.getHeader("Retry-After"));
    }

    @Test
    @DisplayName("RequestCorrelationFilter menghasilkan X-Request-Id di response dan membersihkan MDC")
    void correlationFilter_shouldAttachRequestIdAndClearMdc() throws Exception {
        RequestCorrelationFilter filter = new RequestCorrelationFilter();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/wallet/me");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());

        assertNotNull(res.getHeader(RequestCorrelationFilter.HEADER_NAME));
        assertNull(MDC.get(RequestCorrelationFilter.MDC_KEY));
    }

    @Test
    @DisplayName("Spoofing header X-Forwarded-For tidak dapat mem-bypass rate limit")
    void rateLimit_shouldNotBeBypassedBySpoofedXForwardedFor() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T02:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(fixedClock, true);

        for (int i = 1; i <= 5; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("10.0.0.99");
            req.addHeader("X-Forwarded-For", "192.168.1." + i);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertEquals(200, res.getStatus());
        }

        MockHttpServletRequest sixthReq = new MockHttpServletRequest("POST", "/api/auth/login");
        sixthReq.setRemoteAddr("10.0.0.99");
        sixthReq.addHeader("X-Forwarded-For", "203.0.113.55");
        MockHttpServletResponse sixthRes = new MockHttpServletResponse();
        filter.doFilter(sixthReq, sixthRes, new MockFilterChain());

        assertEquals(429, sixthRes.getStatus());
    }

    @Test
    @DisplayName("RequestCorrelationFilter menolak X-Request-Id berbahaya (CRLF/log injection) dan membuat UUID baru")
    void correlationFilter_shouldRejectUnsafeRequestIdHeader() throws Exception {
        RequestCorrelationFilter filter = new RequestCorrelationFilter();
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/wallet/me");
        req.addHeader(RequestCorrelationFilter.HEADER_NAME, "bad\r\ninjected");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, new MockFilterChain());

        String header = res.getHeader(RequestCorrelationFilter.HEADER_NAME);
        assertNotNull(header);
        assertEquals(36, header.length());
    }

    @Test
    @DisplayName("BE-004: trustProxy=true memakai hop paling kanan X-Forwarded-For dan tidak bisa di-spoof prefix")
    void rateLimit_shouldUseRightmostForwardedIp_whenTrustProxyEnabled() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-26T02:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(fixedClock, true, true, 10_000);

        for (int i = 1; i <= 5; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("172.18.0.2"); // IP reverse proxy Nginx
            req.addHeader("X-Forwarded-For", "198.51.100." + i + ", 203.0.113.10");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertEquals(200, res.getStatus());
        }

        // Attacker mengganti spoofed prefix tapi real client IP (paling kanan) tetap 203.0.113.10 -> 429
        MockHttpServletRequest sixthSameClient = new MockHttpServletRequest("POST", "/api/auth/login");
        sixthSameClient.setRemoteAddr("172.18.0.2");
        sixthSameClient.addHeader("X-Forwarded-For", "198.51.100.99, 203.0.113.10");
        MockHttpServletResponse sixthRes = new MockHttpServletResponse();
        filter.doFilter(sixthSameClient, sixthRes, new MockFilterChain());
        assertEquals(429, sixthRes.getStatus());

        // Client berbeda di balik Nginx yang sama tetap lolos -> 200
        MockHttpServletRequest otherClient = new MockHttpServletRequest("POST", "/api/auth/login");
        otherClient.setRemoteAddr("172.18.0.2");
        otherClient.addHeader("X-Forwarded-For", "203.0.113.20");
        MockHttpServletResponse otherRes = new MockHttpServletResponse();
        filter.doFilter(otherClient, otherRes, new MockFilterChain());
        assertEquals(200, otherRes.getStatus());
    }

    @Test
    @DisplayName("BE-004: Endpoint /api/auth/change-password dibatasi 5 req/menit")
    void rateLimit_shouldLimitChangePasswordAttempts() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-26T02:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(fixedClock, true);

        for (int i = 1; i <= 5; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/change-password");
            req.setRemoteAddr("10.0.0.5");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertEquals(200, res.getStatus());
        }

        MockHttpServletRequest sixth = new MockHttpServletRequest("POST", "/api/auth/change-password");
        sixth.setRemoteAddr("10.0.0.5");
        MockHttpServletResponse sixthRes = new MockHttpServletResponse();
        filter.doFilter(sixth, sixthRes, new MockFilterChain());
        assertEquals(429, sixthRes.getStatus());
    }

    @Test
    @DisplayName("BE-004: Map bucket tidak tumbuh melewati maxBuckets saat flood IP baru")
    void rateLimit_shouldRejectNewKeysWhenBucketCapReached() throws Exception {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-26T02:00:00Z"), ZoneOffset.UTC);
        RateLimitFilter filter = new RateLimitFilter(fixedClock, true, false, 2);

        for (int i = 1; i <= 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/login");
            req.setRemoteAddr("10.0.0." + i);
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, new MockFilterChain());
            assertEquals(200, res.getStatus());
        }

        MockHttpServletRequest thirdIp = new MockHttpServletRequest("POST", "/api/auth/login");
        thirdIp.setRemoteAddr("10.0.0.3");
        MockHttpServletResponse thirdRes = new MockHttpServletResponse();
        filter.doFilter(thirdIp, thirdRes, new MockFilterChain());
        assertEquals(429, thirdRes.getStatus());
        assertNotNull(thirdRes.getHeader("Retry-After"));
    }
}
