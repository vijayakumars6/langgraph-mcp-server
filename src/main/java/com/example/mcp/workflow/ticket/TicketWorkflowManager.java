package com.example.mcp.workflow.ticket;

import com.example.mcp.model.ConversationState;
import com.example.mcp.model.Message;
import com.example.mcp.model.WorkflowStatus;
import com.example.mcp.model.WorkflowType;
import org.bsc.langgraph4j.RunnableConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages stateful LangGraph workflow threads for financial ticket requests.
 *
 * <p>Each thread is keyed by a {@code threadId} and pinned to a {@link WorkflowType}.
 * The appropriate {@link TicketWorkflowGraph} is selected per type, and LangGraph's
 * {@link org.bsc.langgraph4j.checkpoint.MemorySaver} within that graph persists state
 * across turns.
 *
 * <p>Thread-safe via {@link ConcurrentHashMap}.
 */
public class TicketWorkflowManager {

    private static final Logger log = LoggerFactory.getLogger(TicketWorkflowManager.class);

    private final TicketWorkflowFactory factory;

    /** threadId → thread metadata (includes WorkflowType) */
    private final Map<String, TicketThreadMeta> threads = new ConcurrentHashMap<>();

    public TicketWorkflowManager(TicketWorkflowFactory factory) {
        this.factory = factory;
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /**
     * Starts a new ticket workflow thread.
     *
     * @param threadId     desired thread ID (must be unique)
     * @param workflowType type of financial workflow
     * @param context      ticket context (amounts, portfolio ID, accounts, …)
     * @param initialNote  optional operator note to accompany the workflow start
     * @return the initial conversation state after the first graph run
     */
    public ConversationState startWorkflow(
            String threadId,
            WorkflowType workflowType,
            Map<String, Object> context,
            String initialNote
    ) {
        if (threads.containsKey(threadId)) {
            throw new IllegalArgumentException("Thread already exists: " + threadId);
        }
        log.info("Starting {} workflow thread [{}]", workflowType, threadId);
        threads.put(threadId, new TicketThreadMeta(threadId, workflowType, context, System.currentTimeMillis()));

        // Merge workflowType into metadata so nodes can read it from state.
        Map<String, Object> meta = new HashMap<>(context);
        meta.put("workflowType", workflowType.name());

        String userMsg = buildInitialMessage(workflowType, context, initialNote);

        Map<String, Object> input = new HashMap<>();
        input.put("messages", List.of(Message.user(userMsg).toMap()));
        input.put("status",   WorkflowStatus.CREATED.name());
        input.put("metadata", meta);

        return invoke(threadId, workflowType, input);
    }

    /**
     * Continues an existing ticket workflow thread with a follow-up user message.
     */
    public ConversationState continueWorkflow(String threadId, String userMessage) {
        TicketThreadMeta meta = requireThread(threadId);
        log.info("Continuing {} thread [{}]", meta.workflowType(), threadId);

        Map<String, Object> delta = Map.of(
                "messages", List.of(Message.user(userMessage).toMap())
        );
        return invoke(threadId, meta.workflowType(), delta);
    }

    /**
     * Reads the current checkpointed state of a ticket thread.
     */
    public ConversationState getWorkflowState(String threadId) {
        TicketThreadMeta meta = requireThread(threadId);
        var graph = factory.graphFor(meta.workflowType());
        var config = runnableConfig(threadId);
        try {
            var snapshot = graph.compiled().getState(config);
            if (snapshot == null) {
                throw new NoSuchElementException("No state snapshot for thread: " + threadId);
            }
            return snapshot.state();
        } catch (NoSuchElementException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to read state for thread " + threadId, e);
        }
    }

    /**
     * Lists all active ticket workflow threads.
     */
    public List<Map<String, Object>> listWorkflowThreads() {
        return threads.values().stream()
                .map(m -> Map.<String, Object>of(
                        "threadId",     m.threadId(),
                        "workflowType", m.workflowType().name(),
                        "displayName",  m.workflowType().displayName,
                        "createdAt",    m.createdAt(),
                        "context",      m.context()
                ))
                .toList();
    }

    /** Returns the workflow type for an existing thread. */
    public WorkflowType workflowTypeOf(String threadId) {
        return requireThread(threadId).workflowType();
    }

    // -----------------------------------------------------------------------
    // Internal helpers
    // -----------------------------------------------------------------------

    private ConversationState invoke(String threadId, WorkflowType type, Map<String, Object> input) {
        var graph  = factory.graphFor(type);
        var config = runnableConfig(threadId);
        try {
            return graph.compiled()
                    .invoke(input, config)
                    .orElseThrow(() -> new RuntimeException("Graph returned empty state for thread: " + threadId));
        } catch (Exception e) {
            log.error("Workflow invocation failed for thread [{}]: {}", threadId, e.getMessage(), e);
            throw new RuntimeException("Workflow execution failed: " + e.getMessage(), e);
        }
    }

    private TicketThreadMeta requireThread(String threadId) {
        TicketThreadMeta m = threads.get(threadId);
        if (m == null) {
            throw new NoSuchElementException("Unknown ticket thread: " + threadId);
        }
        return m;
    }

    private static RunnableConfig runnableConfig(String threadId) {
        return RunnableConfig.builder().threadId(threadId).build();
    }

    /** Builds a structured initial user message from the workflow context. */
    private static String buildInitialMessage(
            WorkflowType type, Map<String, Object> context, String note) {
        var sb = new StringBuilder();
        sb.append("Initiate ").append(type.displayName).append(" workflow.\n");
        sb.append("Context: ").append(context).append("\n");
        if (note != null && !note.isBlank()) {
            sb.append("Operator note: ").append(note);
        }
        return sb.toString();
    }

    // -----------------------------------------------------------------------
    // Value type
    // -----------------------------------------------------------------------

    private record TicketThreadMeta(
            String threadId,
            WorkflowType workflowType,
            Map<String, Object> context,
            long createdAt
    ) {}
}
