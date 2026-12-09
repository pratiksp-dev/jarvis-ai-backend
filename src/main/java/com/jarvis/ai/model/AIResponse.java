package com.jarvis.ai.model;

/**
 * Provider-independent AI completion response.
 */
public record AIResponse(
        String content,
        String providerId,
        Integer totalTokens,
        long latencyMs
) {}
