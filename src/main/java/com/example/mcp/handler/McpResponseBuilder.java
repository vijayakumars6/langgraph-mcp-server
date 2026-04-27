package com.example.mcp.handler;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.ConversationState;
import com.example.mcp.model.Message;
import com.example.mcp.model.PreCheckResult;
import com.example.mcp.model.WorkflowType;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Converts {@link ConversationState} objects and plain error messages into
 * well-formed MCP {@link CallToolResult} responses.
 *
 * <p>All error results set {@code isError = true} so MCP clients can
 * distinguish workflow errors from successful (possibly empty) responses.
 */
public final class McpResponseBuilder {

    private static final ObjectMapper MAPPER = new ObjectMapper()
            .findAndRegisterModules();  // handles java.time types

    private McpResponseBuilder() {}

    // -----------------------------------------------------------------------
    // Success responses
    // -----------------------------------------------------------------------

    /**
     * Builds a success result from a post-invocation {@link ConversationState}.
     *
     * <p>The JSON payload contains:
     * <ul>
     *   <li>{@code threadId} – the conversation thread identifier</li>
     *   <li>{@code status}   – current {@link com.example.mcp.model.WorkflowStatus}</li>
     *   <li>{@code response} – last assistant or error message content</li>
     *   <li>{@code history}  – full message list (role + content)</li>
     * </ul>
     */
    public static CallToolResult fromState(String threadId, ConversationState state) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("threadId", threadId);
        payload.put("status", state.status().name());

        state.lastAssistantMessage()
                .ifPresentOrElse(
                        m -> payload.put("response", m.content()),
                        () -> payload.put("response", "")
                );

        // Lightweight history: role + content only
        List<Map<String, String>> history = new ArrayList<>();
        for (var msg : state.messages()) {
            history.add(Map.of(
                    "role",    (String) msg.getOrDefault("role", ""),
                    "content", (String) msg.getOrDefault("content", "")
            ));
        }
        payload.put("history", history);

        return new CallToolResult(List.of(new TextContent(toJson(payload))), false);
    }

    /**
     * Builds a success result for a list of threads (used by {@code list_conversations}).
     */
    public static CallToolResult fromThreadList(List<Map<String, Object>> threads) {
        var payload = Map.of("threads", threads, "count", threads.size());
        return new CallToolResult(List.of(new TextContent(toJson(payload))), false);
    }

    /**
     * Builds a simple success confirmation (used by {@code cancel_conversation}).
     */
    public static CallToolResult ok(String message) {
        return new CallToolResult(
                List.of(new TextContent(toJson(Map.of("ok", true, "message", message)))),
                false
        );
    }

    // -----------------------------------------------------------------------
    // Pre-check & workflow-initiation responses
    // -----------------------------------------------------------------------

    /**
     * Serialises a {@link PreCheckResult} for the {@code preCheck} tool.
     *
     * <p>The payload includes every check item (name, status, message) so the
     * operator can see exactly what passed, warned, or failed.
     */
    public static CallToolResult fromPreCheckResult(PreCheckResult result) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("workflowType",       result.ticketType().name());
        payload.put("displayName",        result.ticketType().displayName);
        payload.put("overallStatus",      result.overallStatus().name());
        payload.put("confirmationPrompt", result.confirmationPrompt());

        if (result.confirmationToken() != null && !result.confirmationToken().equals("PENDING")) {
            payload.put("confirmationToken", result.confirmationToken());
        }
        if (result.blockedReason() != null) {
            payload.put("blockedReason", result.blockedReason());
        }

        List<Map<String, Object>> items = new ArrayList<>();
        for (CheckItem item : result.checkItems()) {
            var entry = new LinkedHashMap<String, Object>();
            entry.put("name",    item.name());
            entry.put("status",  item.status().name());
            entry.put("message", item.message());
            if (item.detail() != null) entry.put("detail", item.detail());
            items.add(entry);
        }
        payload.put("checkItems",   items);
        payload.put("passedCount",  result.checkItems().stream().filter(i -> i.status().name().equals("PASSED")).count());
        payload.put("warningCount", result.warningCount());
        payload.put("failedCount",  result.failedCount());

        // Blocked results are errors from the caller's perspective.
        boolean isErr = result.isBlocked();
        return new CallToolResult(List.of(new TextContent(toJson(payload))), isErr);
    }

    /**
     * Serialises the initial state of a newly initiated ticket workflow for
     * the {@code initiateWorkflow} tool response.
     */
    public static CallToolResult fromWorkflowState(
            String threadId, WorkflowType workflowType, ConversationState state) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("workflowThreadId", threadId);
        payload.put("workflowType",     workflowType.name());
        payload.put("displayName",      workflowType.displayName);
        payload.put("status",           state.status().name());

        state.lastAssistantMessage()
                .ifPresentOrElse(
                        m -> payload.put("response", m.content()),
                        () -> payload.put("response", "")
                );

        List<Map<String, String>> history = new ArrayList<>();
        for (var msg : state.messages()) {
            history.add(Map.of(
                    "role",    (String) msg.getOrDefault("role", ""),
                    "content", (String) msg.getOrDefault("content", "")
            ));
        }
        payload.put("history", history);
        payload.put("hint",
                "Use workflowThreadId with continue_conversation or get_conversation_state "
                + "to interact with this workflow.");

        return new CallToolResult(List.of(new TextContent(toJson(payload))), false);
    }

    // -----------------------------------------------------------------------
    // Error responses
    // -----------------------------------------------------------------------

    /**
     * Wraps an exception as an MCP error result ({@code isError = true}).
     *
     * <p>The JSON payload includes:
     * <ul>
     *   <li>{@code error}     – the exception class name</li>
     *   <li>{@code message}   – the exception message</li>
     *   <li>{@code cause}     – root cause message, if different</li>
     * </ul>
     */
    public static CallToolResult fromError(Throwable t) {
        var payload = new LinkedHashMap<String, Object>();
        payload.put("error",   t.getClass().getSimpleName());
        payload.put("message", t.getMessage() != null ? t.getMessage() : "Unknown error");

        Throwable cause = t.getCause();
        if (cause != null && !cause.getMessage().equals(t.getMessage())) {
            payload.put("cause", cause.getMessage());
        }

        return new CallToolResult(List.of(new TextContent(toJson(payload))), true);
    }

    /**
     * Wraps a plain error string as an MCP error result.
     */
    public static CallToolResult fromError(String message) {
        var payload = Map.of("error", "ValidationError", "message", message);
        return new CallToolResult(List.of(new TextContent(toJson(payload))), true);
    }

    // -----------------------------------------------------------------------
    // JSON serialisation
    // -----------------------------------------------------------------------

    static String toJson(Object obj) {
        try {
            return MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            return "{\"error\":\"JSON serialisation failed\",\"message\":\""
                    + e.getMessage().replace("\"", "'") + "\"}";
        }
    }
}
