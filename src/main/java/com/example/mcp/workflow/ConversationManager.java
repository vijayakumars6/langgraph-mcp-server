package com.example.mcp.workflow;

import com.example.mcp.model.ConversationState;
import com.example.mcp.model.Message;
import com.example.mcp.model.WorkflowStatus;
import org.bsc.langgraph4j.RunnableConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages the lifecycle of conversation threads.
 *
 * <p>Each thread is identified by a {@code threadId} (UUID by default).
 * State is persisted by LangGraph's built-in {@link org.bsc.langgraph4j.checkpoint.MemorySaver}
 * checkpointer, so the manager only needs to track which thread IDs exist.
 *
 * <p>Thread-safety: all public methods are safe to call concurrently.
 */
public class ConversationManager {

    private static final Logger log = LoggerFactory.getLogger(ConversationManager.class);

    private final ConversationGraph graph;

    /** Active thread registry: threadId → creation metadata. */
    private final Map<String, ThreadMeta> threads = new ConcurrentHashMap<>();

    public ConversationManager(ConversationGraph graph) {
        this.graph = graph;
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /**
     * Result of {@link #startConversation}: bundles the (possibly auto-generated)
     * thread ID together with the initial conversation state so callers never lose
     * the assigned ID.
     */
    public record StartResult(String threadId, ConversationState state) {}

    /**
     * Starts a new conversation thread.
     *
     * @param userMessage  initial user message
     * @param metadata     arbitrary caller-supplied metadata (may be empty)
     * @param threadId     desired thread ID, or {@code null} to auto-generate a UUID
     * @return {@link StartResult} containing the assigned thread ID and initial state
     */
    public StartResult startConversation(
            String userMessage,
            Map<String, Object> metadata,
            String threadId
    ) {
        String tid = threadId != null && !threadId.isBlank()
                ? threadId
                : UUID.randomUUID().toString();

        if (threads.containsKey(tid)) {
            throw new IllegalArgumentException("Thread already exists: " + tid
                    + ". Use continue_conversation to add messages.");
        }

        log.info("Starting conversation thread [{}]", tid);
        threads.put(tid, new ThreadMeta(tid, System.currentTimeMillis(),
                metadata != null ? metadata : Map.of()));

        Map<String, Object> initialInput = new HashMap<>();
        initialInput.put("messages", List.of(Message.user(userMessage).toMap()));
        initialInput.put("status", WorkflowStatus.CREATED.name());
        initialInput.put("metadata", metadata != null ? metadata : Map.of());

        return new StartResult(tid, invoke(tid, initialInput));
    }

    /**
     * Continues an existing conversation thread with a new user message.
     *
     * @param threadId    the thread to resume
     * @param userMessage the new user message
     * @return the updated conversation state
     */
    public ConversationState continueConversation(String threadId, String userMessage) {
        requireThread(threadId);
        log.info("Continuing conversation thread [{}]", threadId);

        // LangGraph restores state from the checkpointer automatically.
        // We only need to supply the new delta: the incoming user message.
        Map<String, Object> delta = Map.of(
                "messages", List.of(Message.user(userMessage).toMap())
        );

        return invoke(threadId, delta);
    }

    /**
     * Reads the latest checkpointed state for a thread without running the graph.
     */
    public ConversationState getState(String threadId) {
        requireThread(threadId);
        var config = runnableConfig(threadId);
        try {
            // getState returns StateSnapshot directly (not Optional) in langgraph4j 1.5.x
            var snapshot = graph.compiled().getState(config);
            if (snapshot == null) {
                throw new NoSuchElementException("No state snapshot found for thread: " + threadId);
            }
            return snapshot.state();
        } catch (NoSuchElementException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("Failed to read state for thread " + threadId, e);
        }
    }

    /**
     * Returns metadata about all known threads.
     */
    public List<Map<String, Object>> listThreads() {
        return threads.values().stream()
                .map(m -> Map.<String, Object>of(
                        "threadId",  m.threadId(),
                        "createdAt", m.createdAt(),
                        "metadata",  m.metadata()
                ))
                .toList();
    }

    /**
     * Marks a thread as cancelled. State remains readable but no further
     * messages can be appended.
     */
    public void cancelThread(String threadId) {
        requireThread(threadId);
        threads.remove(threadId);
        log.info("Cancelled thread [{}]", threadId);
    }

    // -----------------------------------------------------------------------
    // Internal helpers
    // -----------------------------------------------------------------------

    private ConversationState invoke(String threadId, Map<String, Object> input) {
        var config = runnableConfig(threadId);
        try {
            return graph.compiled()
                    .invoke(input, config)
                    .orElseThrow(() -> new RuntimeException(
                            "Graph returned empty state for thread: " + threadId));
        } catch (Exception e) {
            log.error("Graph invocation failed for thread [{}]: {}", threadId, e.getMessage(), e);
            throw new RuntimeException("Workflow execution failed: " + e.getMessage(), e);
        }
    }

    private static RunnableConfig runnableConfig(String threadId) {
        return RunnableConfig.builder()
                .threadId(threadId)
                .build();
    }

    private void requireThread(String threadId) {
        if (!threads.containsKey(threadId)) {
            throw new NoSuchElementException("Unknown thread: " + threadId);
        }
    }

    // -----------------------------------------------------------------------
    // Value types
    // -----------------------------------------------------------------------

    private record ThreadMeta(String threadId, long createdAt, Map<String, Object> metadata) {}
}
