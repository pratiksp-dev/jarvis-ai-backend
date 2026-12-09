package com.jarvis.ai.model;

import java.util.List;

/**
 * Provider-independent prompt request submitted to an {@link com.jarvis.ai.provider.AIProvider}.
 */
public record AIRequest(
        String systemPrompt,
        List<AIHistoryTurn> history,
        String userMessage
) {}
