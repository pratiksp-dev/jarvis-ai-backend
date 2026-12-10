package com.jarvis.agent.dto;

import com.jarvis.agent.model.ToolRiskLevel;
import java.util.Map;

/**
 * Capability descriptor exposed by {@code GET /api/v1/tools}.
 */
public record ToolDescriptorResponse(
        String name,
        String description,
        ToolRiskLevel riskLevel,
        boolean approvalRequired,
        Map<String, Object> parametersSchema
) {}
