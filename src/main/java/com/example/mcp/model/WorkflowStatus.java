package com.example.mcp.model;

/**
 * Lifecycle status of a single conversation thread.
 */
public enum WorkflowStatus {
    /** Thread has been created but no messages processed yet. */
    CREATED,
    /** Currently executing a LangGraph node. */
    RUNNING,
    /** Waiting for the next user message (human-in-the-loop). */
    AWAITING_INPUT,
    /** Last graph run completed successfully. */
    COMPLETED,
    /** A node raised an unrecoverable exception. */
    FAILED,
    /** Explicitly cancelled by the caller. */
    CANCELLED
}
