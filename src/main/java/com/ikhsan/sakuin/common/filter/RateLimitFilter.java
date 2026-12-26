package com.ikhsan.sakuin.common.filter;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private static final long WINDOW_MILLIS = 60_000L;
    private static final int DEFAULT_MAX_BUCKETS = 10_000;

    private final ConcurrentHashMap<String, Deque<Long>> buckets = new ConcurrentHashMap<>();
    private final Clock clock;
    private final boolean enabled;
    private final boolean trustProxy;
    private final int maxBuckets;

    public RateLimitFilter(Clock clock, boolean enabled) {
        this(clock, enabled, false, DEFAULT_MAX_BUCKETS);
    }

    @Autowired
    public RateLimitFilter(Clock clock,
            @Value("${rate-limit.enabled:true}") boolean enabled,
            @Value("${rate-limit.trust-proxy:false}") boolean trustProxy,
            @Value("${rate-limit.max-buckets:10000}") int maxBuckets) {
        this.clock = clock;
        this.enabled = enabled;
        this.trustProxy = trustProxy;
        this.maxBuckets = Math.max(1, maxBuckets);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        if (!enabled) {
            filterChain.doFilter(request, response);
            return;
        }

        Rule rule = matchRule(request);
        if (rule == null) {
            filterChain.doFilter(request, response);
            return;
        }

        long now = clock.millis();
        long cutoff = now - WINDOW_MILLIS;
        String key = rule.prefix + ":" + resolveKey(request, rule.perUser);

        if (!buckets.containsKey(key) && buckets.size() >= maxBuckets) {
            evictExpired(cutoff);
            if (buckets.size() >= maxBuckets) {
                writeTooManyRequests(response, WINDOW_MILLIS / 1000);
                return;
            }
        }

        Deque<Long> timestamps = buckets.computeIfAbsent(key, k -> new ArrayDeque<>());

        long retryAfterSeconds = 0;
        synchronized (timestamps) {
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= cutoff) {
                timestamps.pollFirst();
            }
            if (timestamps.size() >= rule.maxRequests) {
                long oldest = timestamps.peekFirst();
                retryAfterSeconds = Math.max(1, (WINDOW_MILLIS - (now - oldest) + 999) / 1000);
            } else {
                timestamps.addLast(now);
            }
        }

        if (retryAfterSeconds > 0) {
            writeTooManyRequests(response, retryAfterSeconds);
            return;
        }

        filterChain.doFilter(request, response);
    }

    private void writeTooManyRequests(HttpServletResponse response, long retryAfterSeconds) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"data\":null,\"errors\":\"Terlalu banyak permintaan, coba lagi nanti\"}");
    }

    private void evictExpired(long cutoff) {
        buckets.entrySet().removeIf(entry -> {
            Deque<Long> q = entry.getValue();
            synchronized (q) {
                while (!q.isEmpty() && q.peekFirst() <= cutoff) {
                    q.pollFirst();
                }
                return q.isEmpty();
            }
        });
    }

    private Rule matchRule(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return null;
        }
        String path = request.getRequestURI();
        if ("/api/auth/login".equals(path)) {
            return new Rule("login", 5, false);
        }
        if ("/api/auth/register".equals(path)) {
            return new Rule("register", 3, false);
        }
        if ("/api/auth/change-password".equals(path)) {
            return new Rule("change-password", 5, true);
        }
        if (path != null && path.startsWith("/api/transactions")) {
            return new Rule("tx", 30, true);
        }
        return null;
    }

    private String resolveKey(HttpServletRequest request, boolean perUser) {
        if (perUser) {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated() && auth.getPrincipal() != null) {
                return auth.getPrincipal().toString();
            }
        }
        if (trustProxy) {
            String xff = request.getHeader("X-Forwarded-For");
            if (xff != null && !xff.isBlank()) {
                // Ambil hop paling kanan yang ditambahkan reverse proxy tepercaya (anti spoofing prefix)
                String[] parts = xff.split(",");
                for (int i = parts.length - 1; i >= 0; i--) {
                    String candidate = parts[i].trim();
                    if (!candidate.isEmpty()) {
                        return candidate;
                    }
                }
            }
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }

    private record Rule(String prefix, int maxRequests, boolean perUser) {
    }
}
