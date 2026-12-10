package com.jarvis.ai.model;

import java.util.Map;

/**
 * Structured tool invocation requested by an {@link com.jarvis.ai.provider.AIProvider},
 * including any optional opaque provider verification signature (such as Gemini {@code thoughtSignature}).
 */
public record ToolCall(
        String callId,
        String name,
        Map<String, Object> arguments,
        String signature
) {
    public ToolCall(String callId, String name, Map<String, Object> arguments) {
        this(callId, name, arguments, null);
    }
}
