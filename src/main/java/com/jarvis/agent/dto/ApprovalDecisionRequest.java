package com.jarvis.agent.dto;

import jakarta.validation.constraints.Size;

/**
 * Optional device attribution submitted when approving or denying a pending action.
 */
public record ApprovalDecisionRequest(
        @Size(max = 36) String deviceUid
) {}
