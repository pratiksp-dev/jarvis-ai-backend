package com.jarvis.ai.model;

import java.util.Map;

/**
 * Provider-independent declaration of an executable tool exposed to the AI model.
 */
public record ToolDefinition(
        String name,
        String description,
        Map<String, Object> parametersSchema
) {}
