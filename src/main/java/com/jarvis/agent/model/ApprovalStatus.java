package com.jarvis.agent.model;

/**
 * Lifecycle state of a user confirmation request before executing a sensitive tool.
 */
public enum ApprovalStatus {
    PENDING,
    APPROVED,
    DENIED,
    EXPIRED
}
