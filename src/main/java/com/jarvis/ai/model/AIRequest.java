package com.jarvis.ai.model;

import java.util.List;

/**
 * Provider-independent prompt request submitted to an {@link com.jarvis.ai.provider.AIProvider}.
 */
public record AIRequest(
        String systemPrompt,
        List<AIHistoryTurn> history,
        String userMessage,
        List<ToolDefinition> tools,
        List<AIImageAttachment> attachments
) {
    public AIRequest(String systemPrompt, List<AIHistoryTurn> history, String userMessage) {
        this(systemPrompt, history, userMessage, List.of(), List.of());
    }

    public AIRequest(String systemPrompt, List<AIHistoryTurn> history, String userMessage, List<ToolDefinition> tools) {
        this(systemPrompt, history, userMessage, tools, List.of());
    }
}
