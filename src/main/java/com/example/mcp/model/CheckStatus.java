package com.example.mcp.model;

/**
 * Result of a single pre-check item.
 *
 * <ul>
 *   <li>{@link #PASSED}  – check succeeded with no concerns</li>
 *   <li>{@link #WARNING} – check identified a non-blocking concern</li>
 *   <li>{@link #FAILED}  – check blocked ticket creation</li>
 *   <li>{@link #SKIPPED} – check was not applicable for this ticket type/context</li>
 * </ul>
 */
public enum CheckStatus {
    PASSED,
    WARNING,
    FAILED,
    SKIPPED;

    public boolean isBlocking() {
        return this == FAILED;
    }
}
