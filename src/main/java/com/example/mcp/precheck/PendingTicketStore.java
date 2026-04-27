package com.example.mcp.precheck;

import com.example.mcp.model.PendingTicket;
import com.example.mcp.model.PreCheckResult;
import com.example.mcp.model.WorkflowType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory store for pending workflow requests that have passed pre-checks
 * and are awaiting user confirmation.
 *
 * <p>Confirmation tokens are single-use and expire after {@link #TTL_MINUTES} minutes.
 * Expired entries are purged lazily on the next access.
 *
 * <p>Thread-safe via {@link ConcurrentHashMap}.
 */
public class PendingTicketStore {

    private static final Logger log = LoggerFactory.getLogger(PendingTicketStore.class);
    private static final int TTL_MINUTES = 10;

    private final Map<String, PendingTicket> store = new ConcurrentHashMap<>();

    /**
     * Creates a new {@link PendingTicket}, stores it, and returns the confirmation token.
     */
    public String store(WorkflowType type, Map<String, Object> context, PreCheckResult result) {
        String token = UUID.randomUUID().toString();
        Instant now  = Instant.now();
        var ticket = new PendingTicket(
                token, type, context, result,
                now, now.plus(TTL_MINUTES, ChronoUnit.MINUTES)
        );
        store.put(token, ticket);
        log.debug("Stored pending ticket token={} type={} expires={}", token, type, ticket.expiresAt());
        return token;
    }

    /**
     * Retrieves and removes the pending ticket for the given token.
     * Tokens are single-use — a second call with the same token returns empty.
     *
     * @return the pending ticket, or empty if not found or already consumed
     * @throws IllegalStateException if the token has expired
     */
    public Optional<PendingTicket> consume(String token) {
        PendingTicket ticket = store.remove(token);
        if (ticket == null) {
            log.warn("Confirmation token not found (consumed or never issued): {}", token);
            return Optional.empty();
        }
        if (ticket.isExpired()) {
            log.warn("Confirmation token expired: {}", token);
            throw new IllegalStateException(
                    "Confirmation token has expired (TTL " + TTL_MINUTES + " min). "
                    + "Run preCheck again to get a new token.");
        }
        return Optional.of(ticket);
    }

    /** Peeks at a token without consuming it (useful for status display). */
    public Optional<PendingTicket> peek(String token) {
        return Optional.ofNullable(store.get(token))
                .filter(t -> !t.isExpired());
    }
}
