package com.example.mcp.workflow.ticket;

import com.example.mcp.model.ConversationState;
import com.example.mcp.model.Message;
import com.example.mcp.model.WorkflowStatus;
import com.example.mcp.model.WorkflowType;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * Base class for all ticket-type-specific LangGraph workflow graphs.
 *
 * <p>Provides shared node implementations:
 * <ul>
 *   <li>{@link #validateTicketInput} – common input validation</li>
 *   <li>{@link #handleError}         – error formatting & status update</li>
 *   <li>{@link #routeAfterValidation}– conditional edge function</li>
 * </ul>
 *
 * <p>Subclasses implement {@link #buildGraph()} and add their own workflow-specific
 * nodes. Topology (per subclass):
 * <pre>
 *   START → [validate_ticket_input]
 *               ├─ "error" → [handle_error] → END
 *               └─ "ok"    → [workflow-specific nodes…] → END
 * </pre>
 */
public abstract class TicketWorkflowGraph {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    // Shared node names used by every workflow type
    protected static final String NODE_VALIDATE = "validate_ticket_input";
    protected static final String NODE_ERROR    = "handle_error";

    private final CompiledGraph<ConversationState> compiled;

    protected TicketWorkflowGraph() {
        try {
            this.compiled = buildGraph()
                    .compile(CompileConfig.builder()
                            .checkpointSaver(new MemorySaver())
                            .build());
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to compile workflow graph: " + getClass().getSimpleName(), e);
        }
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    public CompiledGraph<ConversationState> compiled() {
        return compiled;
    }

    /** Returns the {@link WorkflowType} this graph handles. */
    public abstract WorkflowType workflowType();

    // -----------------------------------------------------------------------
    // Template method – subclasses define their full graph topology
    // -----------------------------------------------------------------------

    /**
     * Build and return a complete {@link StateGraph} including common nodes
     * ({@link #NODE_VALIDATE}, {@link #NODE_ERROR}) and all workflow-specific
     * nodes and edges.
     */
    protected abstract StateGraph<ConversationState> buildGraph() throws Exception;

    // -----------------------------------------------------------------------
    // Shared node implementations (available to all subclasses)
    // -----------------------------------------------------------------------

    /**
     * Validates that the latest message is a non-blank user message and that
     * the required ticket context (workflowType, context map) is present in metadata.
     */
    protected Map<String, Object> validateTicketInput(ConversationState state) {
        log.debug("[{}] Node [{}]", workflowType(), NODE_VALIDATE);

        var messages = state.messages();
        if (messages.isEmpty()) {
            return error("No messages in state.");
        }
        var last    = messages.get(messages.size() - 1);
        String role = (String) last.get("role");
        String body = (String) last.get("content");

        if (!Message.ROLE_USER.equals(role)) {
            return error("Expected role=user, got: " + role);
        }
        if (body == null || body.isBlank()) {
            return error("Message content must not be blank.");
        }

        Map<String, Object> meta = state.metadata();
        if (!meta.containsKey("workflowType")) {
            return error("Missing 'workflowType' in metadata.");
        }

        return Map.of("status", WorkflowStatus.RUNNING.name());
    }

    /** Records the error message and sets FAILED status. */
    protected Map<String, Object> handleError(ConversationState state) {
        String msg = state.error().filter(e -> !e.isBlank()).orElse("Unknown workflow error");
        log.warn("[{}] Node [{}]: {}", workflowType(), NODE_ERROR, msg);
        return Map.of(
                "messages", List.of(Message.error("Workflow error: " + msg).toMap()),
                "status",   WorkflowStatus.FAILED.name()
        );
    }

    /** Routing: sends to "error" if there is a non-blank error value, "ok" otherwise. */
    protected String routeAfterValidation(ConversationState state) {
        return state.error().filter(e -> !e.isBlank()).isPresent() ? "error" : "ok";
    }

    // -----------------------------------------------------------------------
    // Shared helpers
    // -----------------------------------------------------------------------

    /** Convenience: set error + FAILED status in one call. */
    protected static Map<String, Object> error(String message) {
        var m = new HashMap<String, Object>();
        m.put("error",  message);
        m.put("status", WorkflowStatus.FAILED.name());
        return m;
    }

    /** Convenience: assemble a successful assistant message update. */
    protected static Map<String, Object> reply(String content) {
        return Map.of(
                "messages", List.of(Message.assistant(content).toMap()),
                "status",   WorkflowStatus.AWAITING_INPUT.name(),
                "error",    ""
        );
    }

    /** Read a string from metadata; returns empty string if absent. */
    @SuppressWarnings("unchecked")
    protected static String metaString(ConversationState state, String key) {
        Object v = state.metadata().get(key);
        return v != null ? v.toString() : "";
    }

    /** Read a double from metadata context map; returns 0 if absent or unparseable. */
    @SuppressWarnings("unchecked")
    protected static double metaDouble(ConversationState state, String contextKey) {
        Object v = state.metadata().getOrDefault(contextKey, null);
        if (v == null) return 0.0;
        try { return Double.parseDouble(v.toString()); }
        catch (NumberFormatException e) { return 0.0; }
    }
}
