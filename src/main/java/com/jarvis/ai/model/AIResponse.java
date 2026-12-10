package com.jarvis.ai.model;

import java.util.List;

/**
 * Provider-independent AI completion response supporting both text replies and structured tool calls.
 */
public record AIResponse(
        String content,
        String providerId,
        Integer totalTokens,
        long latencyMs,
        List<ToolCall> toolCalls
) {
    public AIResponse(String content, String providerId, Integer totalTokens, long latencyMs) {
        this(content, providerId, totalTokens, latencyMs, List.of());
    }

    public boolean hasToolCalls() {
        return toolCalls != null && !toolCalls.isEmpty();
    }
}
