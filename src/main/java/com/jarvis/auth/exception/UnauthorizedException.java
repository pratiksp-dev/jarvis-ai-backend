package com.jarvis.auth.exception;

/**
 * Raised when a caller lacks a valid authenticated operator session.
 */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
