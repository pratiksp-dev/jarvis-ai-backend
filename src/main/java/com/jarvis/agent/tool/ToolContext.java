package com.jarvis.agent.tool;

/**
 * Runtime device, owner, and conversation context passed to each {@link AgentTool} execution.
 */
public record ToolContext(
        Long conversationId,
        Long taskRunId,
        String deviceUid,
        Double latitude,
        Double longitude,
        String localTime,
        String timeZone,
        String ownerKey
) {
    public ToolContext(
            Long conversationId,
            Long taskRunId,
            String deviceUid,
            Double latitude,
            Double longitude,
            String localTime,
            String timeZone
    ) {
        this(conversationId, taskRunId, deviceUid, latitude, longitude, localTime, timeZone, "local-owner");
    }
}
