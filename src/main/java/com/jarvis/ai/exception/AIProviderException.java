package com.jarvis.ai.exception;

/**
 * Raised when an upstream AI provider fails to produce a valid completion.
 */
public class AIProviderException extends RuntimeException {

    public AIProviderException(String message) {
        super(message);
    }

    public AIProviderException(String message, Throwable cause) {
        super(message, cause);
    }
}
