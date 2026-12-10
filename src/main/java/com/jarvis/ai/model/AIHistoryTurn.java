package com.jarvis.ai.model;

import com.jarvis.conversation.model.MessageRole;
import java.util.List;
import java.util.Map;

/**
 * Represents a single conversational or tool-execution turn passed to an {@link com.jarvis.ai.provider.AIProvider}.
 */
public record AIHistoryTurn(
        MessageRole role,
        String content,
        TurnKind kind,
        List<ToolCall> toolCalls,
        String toolName,
        Map<String, Object> toolResponse
) {
    public enum TurnKind {
        TEXT,
        TOOL_CALL,
        TOOL_RESULT
    }

    public AIHistoryTurn(MessageRole role, String content) {
        this(role, content, TurnKind.TEXT, List.of(), null, null);
    }

    public static AIHistoryTurn toolCallTurn(List<ToolCall> toolCalls) {
        return new AIHistoryTurn(
                MessageRole.ASSISTANT,
                null,
                TurnKind.TOOL_CALL,
                toolCalls != null ? List.copyOf(toolCalls) : List.of(),
                null,
                null
        );
    }

    public static AIHistoryTurn toolResultTurn(String toolName, Map<String, Object> toolResponse) {
        return new AIHistoryTurn(
                MessageRole.USER,
                null,
                TurnKind.TOOL_RESULT,
                List.of(),
                toolName,
                toolResponse != null ? Map.copyOf(toolResponse) : Map.of()
        );
    }
}
