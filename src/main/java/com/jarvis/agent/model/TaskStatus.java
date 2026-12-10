package com.jarvis.agent.model;

/**
 * Lifecycle state of an autonomous or tool-assisted user turn.
 */
public enum TaskStatus {
    SUBMITTED,
    PLANNING,
    EXECUTING,
    AWAITING_APPROVAL,
    COMPLETED,
    FAILED
}
