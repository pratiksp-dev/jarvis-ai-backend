package com.jarvis.common.exception;

/**
 * Thrown when a requested domain entity cannot be found.
 */
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
