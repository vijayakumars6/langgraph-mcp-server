package com.example.mcp.model;

import java.util.List;
import java.util.Map;

/**
 * The aggregated result of all pre-checks for a pending financial workflow request.
 *
 * <p>Returned by the {@code preCheck} MCP tool. The caller must pass
 * {@link #confirmationToken} to {@code initiateWorkflow} to proceed.
 *
 * @param confirmationToken  single-use token (expires in 10 min) — null when BLOCKED
 * @param ticketType         the financial workflow type being requested
 * @param overallStatus      aggregate status derived from all check items
 * @param checkItems         ordered list of every check that was run
 * @param confirmationPrompt human-readable summary telling the user what to do next
 * @param blockedReason      populated only when {@code overallStatus == BLOCKED}
 * @param context            the original context payload submitted by the caller
 */
public record PreCheckResult(
        String confirmationToken,
        WorkflowType ticketType,        // field intentionally named ticketType for JSON compat
        OverallStatus overallStatus,
        List<CheckItem> checkItems,
        String confirmationPrompt,
        String blockedReason,
        Map<String, Object> context
) {

    /**
     * Aggregate status of all pre-checks combined.
     */
    public enum OverallStatus {
        /** All checks passed — workflow can be initiated. */
        READY,
        /** Checks passed but at least one warning raised — operator should review. */
        READY_WITH_WARNINGS,
        /** At least one check failed — workflow creation is blocked. */
        BLOCKED
    }

    public boolean isBlocked() {
        return overallStatus == OverallStatus.BLOCKED;
    }

    public long warningCount() {
        return checkItems.stream().filter(c -> c.status() == CheckStatus.WARNING).count();
    }

    public long failedCount() {
        return checkItems.stream().filter(CheckItem::isBlocking).count();
    }

    /** Builds a {@link PreCheckResult} from the completed list of check items. */
    public static PreCheckResult build(
            String token,
            WorkflowType type,
            List<CheckItem> items,
            Map<String, Object> context
    ) {
        boolean hasFailure = items.stream().anyMatch(CheckItem::isBlocking);
        boolean hasWarning = items.stream().anyMatch(c -> c.status() == CheckStatus.WARNING);

        OverallStatus overall;
        String prompt;
        String blocked = null;

        if (hasFailure) {
            overall = OverallStatus.BLOCKED;
            String failMsg = items.stream()
                    .filter(CheckItem::isBlocking)
                    .map(CheckItem::message)
                    .findFirst()
                    .orElse("Pre-check failed");
            blocked = failMsg;
            prompt  = "Workflow creation is BLOCKED: " + failMsg
                    + ". Resolve the issue and run preCheck again.";
        } else if (hasWarning) {
            long wCount = items.stream().filter(c -> c.status() == CheckStatus.WARNING).count();
            overall = OverallStatus.READY_WITH_WARNINGS;
            prompt  = String.format(
                    "Ready to initiate %s workflow. %d warning(s) require your attention. "
                    + "Use confirmationToken=%s to proceed with initiateWorkflow.",
                    type.displayName, wCount, token);
        } else {
            overall = OverallStatus.READY;
            prompt  = String.format(
                    "All checks passed. Use confirmationToken=%s to initiate the %s workflow.",
                    token, type.displayName);
        }

        return new PreCheckResult(token, type, overall, items, prompt, blocked, context);
    }
}
