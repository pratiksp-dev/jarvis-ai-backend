package com.jarvis.agent.tool;

/**
 * Runtime device and conversation context passed to each {@link AgentTool} execution.
 */
public record ToolContext(
        Long conversationId,
        Long taskRunId,
        String deviceUid,
        Double latitude,
        Double longitude,
        String localTime,
        String timeZone
) {}
