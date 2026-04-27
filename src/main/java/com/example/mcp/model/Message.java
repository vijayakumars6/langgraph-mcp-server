package com.example.mcp.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;

/**
 * A single message in a conversation thread.
 */
public record Message(
        @JsonProperty("role") String role,
        @JsonProperty("content") String content,
        @JsonProperty("timestamp") Instant timestamp
) {
    /** Valid roles that flow through the LangGraph workflow. */
    public static final String ROLE_USER      = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_SYSTEM    = "system";
    public static final String ROLE_ERROR     = "error";

    @JsonCreator
    public Message {}

    public static Message user(String content) {
        return new Message(ROLE_USER, content, Instant.now());
    }

    public static Message assistant(String content) {
        return new Message(ROLE_ASSISTANT, content, Instant.now());
    }

    public static Message error(String content) {
        return new Message(ROLE_ERROR, content, Instant.now());
    }

    /** Serialize to the simple map form used inside the LangGraph state. */
    public java.util.Map<String, Object> toMap() {
        return java.util.Map.of(
                "role", role,
                "content", content,
                "timestamp", timestamp.toString()
        );
    }

    public static Message fromMap(java.util.Map<?, ?> map) {
        return new Message(
                (String) map.get("role"),
                (String) map.get("content"),
                map.containsKey("timestamp")
                        ? Instant.parse((String) map.get("timestamp"))
                        : Instant.now()
        );
    }
}
