package com.example.mcp.model;

import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.AppenderChannel;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;

import java.util.*;
import java.util.function.Supplier;

/**
 * LangGraph state schema for a single conversation thread.
 *
 * <p>Channel semantics:
 * <ul>
 *   <li>{@code messages}   – appendable list; every node adds entries, never overwrites.</li>
 *   <li>{@code status}     – last-value; overwritten by each node that transitions the status.</li>
 *   <li>{@code error}      – last-value; set by the error-handler node, cleared on success.</li>
 *   <li>{@code metadata}   – last-value; arbitrary key/value bag supplied at thread creation.</li>
 * </ul>
 */
public class ConversationState extends AgentState {

    // -----------------------------------------------------------------------
    // Channel / schema definition (required by StateGraph constructor)
    // -----------------------------------------------------------------------

    public static final Map<String, Channel<?>> SCHEMA = Map.of(
            // appendable: every update appends to the list rather than replacing it
            "messages", AppenderChannel.of(ArrayList::new),
            // last-value: each update overwrites the previous value
            "status",   Channels.base((Supplier<String>) () -> WorkflowStatus.CREATED.name()),
            "error",    Channels.base((Supplier<String>) () -> ""),
            "metadata", Channels.base((Supplier<Map<String, Object>>) Map::of)
    );

    public ConversationState(Map<String, Object> initData) {
        super(initData);
    }

    // -----------------------------------------------------------------------
    // Typed accessors
    // -----------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> messages() {
        return this.<List<Map<String, Object>>>value("messages").orElse(List.of());
    }

    public WorkflowStatus status() {
        String raw = this.<String>value("status").orElse(WorkflowStatus.CREATED.name());
        return WorkflowStatus.valueOf(raw);
    }

    public Optional<String> error() {
        return this.value("error");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> metadata() {
        return this.<Map<String, Object>>value("metadata").orElse(Map.of());
    }

    /** Convenience: last assistant or error message from the history. */
    public Optional<Message> lastAssistantMessage() {
        var msgs = messages();
        for (int i = msgs.size() - 1; i >= 0; i--) {
            var m = msgs.get(i);
            String role = (String) m.get("role");
            if (Message.ROLE_ASSISTANT.equals(role) || Message.ROLE_ERROR.equals(role)) {
                return Optional.of(Message.fromMap(m));
            }
        }
        return Optional.empty();
    }
}
