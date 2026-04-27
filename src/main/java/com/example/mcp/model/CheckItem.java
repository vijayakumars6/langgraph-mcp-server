package com.example.mcp.model;

/**
 * A single named check and its outcome, returned as part of a {@link PreCheckResult}.
 *
 * @param name    machine-readable check name (e.g. {@code "auth_check"})
 * @param status  outcome of the check
 * @param message short human-readable explanation
 * @param detail  optional extended detail (stack trace, remediation hint, etc.)
 */
public record CheckItem(
        String name,
        CheckStatus status,
        String message,
        String detail
) {
    /** Factory – successful check with no extra detail. */
    public static CheckItem passed(String name, String message) {
        return new CheckItem(name, CheckStatus.PASSED, message, null);
    }

    /** Factory – warning check (non-blocking). */
    public static CheckItem warning(String name, String message) {
        return new CheckItem(name, CheckStatus.WARNING, message, null);
    }

    /** Factory – warning with remediation detail. */
    public static CheckItem warning(String name, String message, String detail) {
        return new CheckItem(name, CheckStatus.WARNING, message, detail);
    }

    /** Factory – failed check that blocks ticket creation. */
    public static CheckItem failed(String name, String message) {
        return new CheckItem(name, CheckStatus.FAILED, message, null);
    }

    /** Factory – failed with extended detail. */
    public static CheckItem failed(String name, String message, String detail) {
        return new CheckItem(name, CheckStatus.FAILED, message, detail);
    }

    /** Factory – skipped check (not applicable). */
    public static CheckItem skipped(String name, String reason) {
        return new CheckItem(name, CheckStatus.SKIPPED, reason, null);
    }

    public boolean isBlocking() {
        return status.isBlocking();
    }
}
