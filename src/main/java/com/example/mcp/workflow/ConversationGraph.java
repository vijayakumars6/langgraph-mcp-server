package com.example.mcp.workflow;

import com.example.mcp.model.ConversationState;
import com.example.mcp.model.Message;
import com.example.mcp.model.WorkflowStatus;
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
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;

/**
 * Builds and owns the compiled LangGraph that powers every conversation thread.
 *
 * <p>Graph topology:
 * <pre>
 *   START
 *     │
 *     ▼
 *  [validate_input]
 *     │
 *     ├─ "error"   ──► [handle_error] ──► END
 *     │
 *     └─ "ok"      ──► [generate_response] ──► END
 * </pre>
 *
 * <p>The {@link MemorySaver} checkpointer persists state between invocations on
 * the same {@code threadId}, enabling multi-turn conversations without
 * re-sending history.
 *
 * <p>To plug in a real LLM, replace the body of {@link #generateResponse} with
 * a call to your preferred SDK (Anthropic, OpenAI, Bedrock, etc.).
 */
public class ConversationGraph {

    private static final Logger log = LoggerFactory.getLogger(ConversationGraph.class);

    private static final String NODE_VALIDATE = "validate_input";
    private static final String NODE_RESPOND  = "generate_response";
    private static final String NODE_ERROR    = "handle_error";

    private final CompiledGraph<ConversationState> compiled;

    // -----------------------------------------------------------------------
    // Construction
    // -----------------------------------------------------------------------

    public ConversationGraph() {
        try {
            var checkpointer = new MemorySaver();
            this.compiled = buildGraph()
                    .compile(CompileConfig.builder()
                            .checkpointSaver(checkpointer)
                            .build());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to compile ConversationGraph", e);
        }
    }

    // -----------------------------------------------------------------------
    // Public API
    // -----------------------------------------------------------------------

    /** Returns the compiled, checkpointed graph ready for invocation. */
    public CompiledGraph<ConversationState> compiled() {
        return compiled;
    }

    // -----------------------------------------------------------------------
    // Graph definition
    // -----------------------------------------------------------------------

    private StateGraph<ConversationState> buildGraph() throws Exception {
        return new StateGraph<>(ConversationState.SCHEMA, ConversationState::new)
                // --- Nodes ---
                .addNode(NODE_VALIDATE, node_async(this::validateInput))
                .addNode(NODE_RESPOND,  node_async(this::generateResponse))
                .addNode(NODE_ERROR,    node_async(this::handleError))

                // --- Edges ---
                .addEdge(START, NODE_VALIDATE)

                // Conditional routing after validation
                .addConditionalEdges(
                        NODE_VALIDATE,
                        edge_async(this::routeAfterValidation),
                        Map.of(
                                "ok",    NODE_RESPOND,
                                "error", NODE_ERROR
                        )
                )

                .addEdge(NODE_RESPOND, END)
                .addEdge(NODE_ERROR,   END);
    }

    // -----------------------------------------------------------------------
    // Node implementations
    // -----------------------------------------------------------------------

    /**
     * Validates that the last message is a non-empty user message.
     * Sets status = RUNNING on success, FAILED on validation error.
     */
    private Map<String, Object> validateInput(ConversationState state) {
        log.debug("Node [{}]: validating input", NODE_VALIDATE);

        var messages = state.messages();
        if (messages.isEmpty()) {
            return errorUpdate("No messages found in state");
        }

        var lastMsg = messages.get(messages.size() - 1);
        String role    = (String) lastMsg.get("role");
        String content = (String) lastMsg.get("content");

        if (!Message.ROLE_USER.equals(role)) {
            return errorUpdate("Expected last message role=user, got: " + role);
        }
        if (content == null || content.isBlank()) {
            return errorUpdate("User message content must not be blank");
        }

        return Map.of("status", WorkflowStatus.RUNNING.name());
    }

    /**
     * Generates the assistant reply.
     *
     * <p><strong>Extend this method</strong> to call a real LLM or run tool logic.
     * The current implementation echoes the user input with simple pattern routing
     * to illustrate multi-node conditional flows.
     */
    private Map<String, Object> generateResponse(ConversationState state) {
        log.debug("Node [{}]: generating response", NODE_RESPOND);

        var messages = state.messages();
        var lastMsg  = messages.get(messages.size() - 1);
        String userInput = (String) lastMsg.get("content");

        try {
            // -----------------------------------------------------------------
            // Plug in your LLM call here, e.g.:
            //   var reply = anthropicClient.messages().create(...);
            // -----------------------------------------------------------------
            String reply = buildEchoReply(userInput, messages.size());

            var assistantMsg = Message.assistant(reply);
            return Map.of(
                    "messages", List.of(assistantMsg.toMap()),
                    "status",   WorkflowStatus.AWAITING_INPUT.name(),
                    "error",    ""
            );
        } catch (Exception e) {
            log.error("Response generation failed", e);
            return errorUpdate("Response generation failed: " + e.getMessage());
        }
    }

    /**
     * Records the error into state so it surfaces back through the MCP tool result.
     */
    private Map<String, Object> handleError(ConversationState state) {
        String errorMsg = state.error().orElse("Unknown error");
        log.warn("Node [{}]: handling error: {}", NODE_ERROR, errorMsg);

        var errorMsg2 = Message.error("Workflow error: " + errorMsg);
        return Map.of(
                "messages", List.of(errorMsg2.toMap()),
                "status",   WorkflowStatus.FAILED.name()
        );
    }

    // -----------------------------------------------------------------------
    // Edge conditions
    // -----------------------------------------------------------------------

    private String routeAfterValidation(ConversationState state) {
        return state.error().filter(e -> !e.isBlank()).isPresent() ? "error" : "ok";
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static Map<String, Object> errorUpdate(String message) {
        var updates = new HashMap<String, Object>();
        updates.put("error", message);
        updates.put("status", WorkflowStatus.FAILED.name());
        return updates;
    }

    /**
     * Toy response builder – replace with real LLM integration.
     */
    private static String buildEchoReply(String userInput, int historySize) {
        String lower = userInput.toLowerCase();
        if (lower.contains("hello") || lower.contains("hi")) {
            return "Hello! I'm a stateful LangGraph workflow. How can I help you today?";
        }
        if (lower.contains("history") || lower.contains("messages")) {
            return "This conversation has " + historySize + " message(s) so far.";
        }
        if (lower.contains("help")) {
            return """
                    Available capabilities:
                    • Multi-turn stateful conversations (state persisted by LangGraph MemorySaver)
                    • start_conversation  – open a new thread
                    • continue_conversation – add messages to an existing thread
                    • get_conversation_state – inspect the full thread state
                    • list_conversations – enumerate active threads
                    """;
        }
        return "You said: \"" + userInput + "\". (Turn " + historySize + " of this conversation.)";
    }
}
