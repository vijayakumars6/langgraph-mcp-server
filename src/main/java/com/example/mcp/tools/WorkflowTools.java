package com.example.mcp.tools;

import com.example.mcp.handler.McpResponseBuilder;
import com.example.mcp.workflow.ConversationManager;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Registers all MCP tools that expose the LangGraph workflow to MCP clients.
 *
 * <p>Tools:
 * <ol>
 *   <li>{@code start_conversation}    – create a thread and process the first message</li>
 *   <li>{@code continue_conversation} – append a user message to an existing thread</li>
 *   <li>{@code get_conversation_state}– inspect full thread state (messages, status)</li>
 *   <li>{@code list_conversations}    – enumerate active thread IDs</li>
 *   <li>{@code cancel_conversation}   – terminate and remove a thread</li>
 * </ol>
 *
 * <p>All tools return JSON. On errors {@code isError} is set to {@code true}
 * so that MCP clients can distinguish application errors from empty results.
 */
public final class WorkflowTools {

    private static final Logger log = LoggerFactory.getLogger(WorkflowTools.class);
    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final ConversationManager manager;

    public WorkflowTools(ConversationManager manager) {
        this.manager = manager;
    }

    // -----------------------------------------------------------------------
    // Tool registration
    // -----------------------------------------------------------------------

    /** Returns all tool specifications ready to register with the MCP server. */
    public List<SyncToolSpecification> all() {
        return List.of(
                startConversation(),
                continueConversation(),
                getConversationState(),
                listConversations(),
                cancelConversation()
        );
    }

    // -----------------------------------------------------------------------
    // 1. start_conversation
    // -----------------------------------------------------------------------

    private SyncToolSpecification startConversation() {
        var schema = schema("""
                {
                  "type": "object",
                  "properties": {
                    "message": {
                      "type": "string",
                      "description": "The initial user message to start the conversation."
                    },
                    "threadId": {
                      "type": "string",
                      "description": "Optional. Custom thread ID (UUID recommended). Auto-generated if omitted."
                    },
                    "metadata": {
                      "type": "object",
                      "description": "Optional. Arbitrary key-value pairs to attach to the thread.",
                      "additionalProperties": true
                    }
                  },
                  "required": ["message"]
                }
                """);

        return new SyncToolSpecification(
                new Tool("start_conversation",
                        "Start a new stateful LangGraph conversation thread. "
                        + "Returns the thread ID, the assistant response, and the full message history.",
                        schema),
                (exchange, args) -> {
                    try {
                        String message  = requireString(args, "message");
                        String threadId = (String) args.get("threadId");

                        @SuppressWarnings("unchecked")
                        Map<String, Object> metadata = args.containsKey("metadata")
                                ? (Map<String, Object>) args.get("metadata")
                                : Map.of();

                        log.info("Tool [start_conversation] requested threadId={}", threadId);
                        var result = manager.startConversation(message, metadata, threadId);
                        log.info("Tool [start_conversation] assigned threadId={}", result.threadId());
                        return McpResponseBuilder.fromState(result.threadId(), result.state());

                    } catch (IllegalArgumentException e) {
                        log.warn("start_conversation validation error: {}", e.getMessage());
                        return McpResponseBuilder.fromError(e.getMessage());
                    } catch (Exception e) {
                        log.error("start_conversation failed", e);
                        return McpResponseBuilder.fromError(e);
                    }
                }
        );
    }

    // -----------------------------------------------------------------------
    // 2. continue_conversation
    // -----------------------------------------------------------------------

    private SyncToolSpecification continueConversation() {
        var schema = schema("""
                {
                  "type": "object",
                  "properties": {
                    "threadId": {
                      "type": "string",
                      "description": "The thread ID returned by start_conversation."
                    },
                    "message": {
                      "type": "string",
                      "description": "The next user message to append to the conversation."
                    }
                  },
                  "required": ["threadId", "message"]
                }
                """);

        return new SyncToolSpecification(
                new Tool("continue_conversation",
                        "Continue an existing LangGraph conversation thread with a new user message. "
                        + "The full conversation history is automatically restored from the checkpointer.",
                        schema),
                (exchange, args) -> {
                    String threadId = null;
                    try {
                        threadId = requireString(args, "threadId");
                        String message = requireString(args, "message");

                        log.info("Tool [continue_conversation] threadId={}", threadId);
                        var state = manager.continueConversation(threadId, message);
                        return McpResponseBuilder.fromState(threadId, state);

                    } catch (NoSuchElementException e) {
                        return McpResponseBuilder.fromError(
                                "Thread not found: " + threadId + ". Call start_conversation first.");
                    } catch (IllegalArgumentException e) {
                        return McpResponseBuilder.fromError(e.getMessage());
                    } catch (Exception e) {
                        log.error("continue_conversation failed for thread {}", threadId, e);
                        return McpResponseBuilder.fromError(e);
                    }
                }
        );
    }

    // -----------------------------------------------------------------------
    // 3. get_conversation_state
    // -----------------------------------------------------------------------

    private SyncToolSpecification getConversationState() {
        var schema = schema("""
                {
                  "type": "object",
                  "properties": {
                    "threadId": {
                      "type": "string",
                      "description": "The thread ID to inspect."
                    }
                  },
                  "required": ["threadId"]
                }
                """);

        return new SyncToolSpecification(
                new Tool("get_conversation_state",
                        "Retrieve the current LangGraph state for a conversation thread, "
                        + "including full message history, workflow status, and any error details.",
                        schema),
                (exchange, args) -> {
                    String threadId = null;
                    try {
                        threadId = requireString(args, "threadId");
                        log.info("Tool [get_conversation_state] threadId={}", threadId);
                        var state = manager.getState(threadId);
                        return McpResponseBuilder.fromState(threadId, state);

                    } catch (NoSuchElementException e) {
                        return McpResponseBuilder.fromError(
                                "Thread not found: " + threadId);
                    } catch (Exception e) {
                        log.error("get_conversation_state failed for thread {}", threadId, e);
                        return McpResponseBuilder.fromError(e);
                    }
                }
        );
    }

    // -----------------------------------------------------------------------
    // 4. list_conversations
    // -----------------------------------------------------------------------

    private SyncToolSpecification listConversations() {
        var schema = schema("""
                {
                  "type": "object",
                  "properties": {}
                }
                """);

        return new SyncToolSpecification(
                new Tool("list_conversations",
                        "List all active conversation thread IDs along with their creation timestamps "
                        + "and metadata.",
                        schema),
                (exchange, args) -> {
                    try {
                        log.info("Tool [list_conversations]");
                        var threads = manager.listThreads();
                        return McpResponseBuilder.fromThreadList(threads);
                    } catch (Exception e) {
                        log.error("list_conversations failed", e);
                        return McpResponseBuilder.fromError(e);
                    }
                }
        );
    }

    // -----------------------------------------------------------------------
    // 5. cancel_conversation
    // -----------------------------------------------------------------------

    private SyncToolSpecification cancelConversation() {
        var schema = schema("""
                {
                  "type": "object",
                  "properties": {
                    "threadId": {
                      "type": "string",
                      "description": "The thread ID to cancel."
                    }
                  },
                  "required": ["threadId"]
                }
                """);

        return new SyncToolSpecification(
                new Tool("cancel_conversation",
                        "Cancel and remove an active conversation thread. "
                        + "The thread's checkpointed state is discarded.",
                        schema),
                (exchange, args) -> {
                    String threadId = null;
                    try {
                        threadId = requireString(args, "threadId");
                        log.info("Tool [cancel_conversation] threadId={}", threadId);
                        manager.cancelThread(threadId);
                        return McpResponseBuilder.ok("Thread " + threadId + " has been cancelled.");
                    } catch (NoSuchElementException e) {
                        return McpResponseBuilder.fromError("Thread not found: " + threadId);
                    } catch (Exception e) {
                        log.error("cancel_conversation failed for thread {}", threadId, e);
                        return McpResponseBuilder.fromError(e);
                    }
                }
        );
    }

    // -----------------------------------------------------------------------
    // Utilities
    // -----------------------------------------------------------------------

    /**
     * Returns the raw JSON string directly. The {@link Tool} constructor
     * accepts a JSON string schema — no extra parsing needed.
     */
    private static String schema(String json) {
        return json.stripIndent().strip();
    }

    private static String requireString(Map<String, Object> args, String key) {
        Object val = args.get(key);
        if (val == null || val.toString().isBlank()) {
            throw new IllegalArgumentException("Parameter '" + key + "' is required and must not be blank.");
        }
        return val.toString().trim();
    }

}
