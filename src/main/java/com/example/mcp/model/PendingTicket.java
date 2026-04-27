package com.example.mcp.model;

import java.time.Instant;
import java.util.Map;

/**
 * A financial workflow request that has passed pre-checks and is awaiting
 * user confirmation before the LangGraph workflow is started.
 *
 * <p>Stored in {@link com.example.mcp.precheck.PendingTicketStore} and consumed
 * (single-use) when the caller calls {@code initiateWorkflow}.
 *
 * @param confirmationToken  unique token matching the one in {@link PreCheckResult}
 * @param workflowType       type of workflow to initiate on confirmation
 * @param context            original context payload from the {@code preCheck} call
 * @param preCheckResult     the full pre-check result (for audit / re-display)
 * @param createdAt          when the pending ticket was created
 * @param expiresAt          when this pending ticket expires (default: 10 minutes)
 */
public record PendingTicket(
        String confirmationToken,
        WorkflowType workflowType,
        Map<String, Object> context,
        PreCheckResult preCheckResult,
        Instant createdAt,
        Instant expiresAt
) {
    public boolean isExpired() {
        return Instant.now().isAfter(expiresAt);
    }
}
