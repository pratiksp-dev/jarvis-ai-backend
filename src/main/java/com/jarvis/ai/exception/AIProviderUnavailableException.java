package com.jarvis.ai.exception;

/**
 * Raised when the configured AI provider is missing credentials or disabled.
 */
public class AIProviderUnavailableException extends RuntimeException {

    public AIProviderUnavailableException(String message) {
        super(message);
    }
}
