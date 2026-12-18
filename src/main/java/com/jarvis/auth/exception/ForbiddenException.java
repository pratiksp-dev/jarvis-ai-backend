package com.jarvis.auth.exception;

/**
 * Raised when a caller lacks permission or fails CSRF verification for a requested operation.
 */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
