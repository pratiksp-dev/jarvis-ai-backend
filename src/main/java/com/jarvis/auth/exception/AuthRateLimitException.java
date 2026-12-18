package com.jarvis.auth.exception;

/**
 * Raised when authentication attempts exceed allowed IP rate limits or account lockout thresholds.
 */
public class AuthRateLimitException extends RuntimeException {

    private final long retryAfterSeconds;

    public AuthRateLimitException(String message, long retryAfterSeconds) {
        super(message);
        this.retryAfterSeconds = Math.max(1L, retryAfterSeconds);
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
