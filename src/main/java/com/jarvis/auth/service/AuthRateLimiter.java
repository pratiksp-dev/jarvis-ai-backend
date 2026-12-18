package com.jarvis.auth.service;

import com.jarvis.auth.exception.AuthRateLimitException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Per-client IP sliding-window rate limiter guarding authentication endpoints against floods.
 */
@Component
public class AuthRateLimiter {

    private final int maxAttemptsPerMinute;
    private final Map<String, Deque<Instant>> attemptsByKey = new ConcurrentHashMap<>();

    public AuthRateLimiter(@Value("${app.security.auth-rate-limit-per-min:15}") int maxAttemptsPerMinute) {
        this.maxAttemptsPerMinute = Math.max(3, maxAttemptsPerMinute);
    }

    public void checkAllowed(String clientKey) {
        String key = (clientKey == null || clientKey.isBlank()) ? "unknown" : clientKey.trim();
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(60);

        Deque<Instant> bucket = attemptsByKey.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (bucket) {
            while (!bucket.isEmpty() && bucket.peekFirst().isBefore(cutoff)) {
                bucket.pollFirst();
            }
            if (bucket.size() >= maxAttemptsPerMinute) {
                Instant oldest = bucket.peekFirst();
                long retryAfter = oldest != null ? Math.max(1L, 60L - (now.getEpochSecond() - oldest.getEpochSecond())) : 60L;
                throw new AuthRateLimitException("Too many authentication requests. Try again shortly.", retryAfter);
            }
            bucket.addLast(now);
        }
    }
}
