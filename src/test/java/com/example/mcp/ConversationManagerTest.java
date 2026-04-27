package com.example.mcp;

import com.example.mcp.model.WorkflowStatus;
import com.example.mcp.workflow.ConversationGraph;
import com.example.mcp.workflow.ConversationManager;
import com.example.mcp.workflow.ConversationManager.StartResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for {@link ConversationManager}.
 */
class ConversationManagerTest {

    private ConversationManager manager;

    @BeforeEach
    void setUp() {
        manager = new ConversationManager(new ConversationGraph());
    }

    // -----------------------------------------------------------------------
    // Happy-path tests
    // -----------------------------------------------------------------------

    @Test
    void startConversation_returnsAssistantResponse() {
        StartResult result = manager.startConversation("Hello", Map.of(), null);

        assertNotNull(result.threadId(), "threadId must not be null");
        assertFalse(result.threadId().isBlank(), "threadId must not be blank");
        assertSame(WorkflowStatus.AWAITING_INPUT, result.state().status());
        assertTrue(result.state().messages().size() >= 2);

        var lastMsg = result.state().lastAssistantMessage();
        assertTrue(lastMsg.isPresent());
        assertFalse(lastMsg.get().content().isBlank());
    }

    @Test
    void startConversation_noThreadIdSupplied_autoGeneratesUUID() {
        var r1 = manager.startConversation("msg1", Map.of(), null);
        var r2 = manager.startConversation("msg2", Map.of(), null);

        assertNotNull(r1.threadId());
        assertNotNull(r2.threadId());
        assertNotEquals(r1.threadId(), r2.threadId(), "Each auto-generated threadId must be unique");
    }

    @Test
    void startConversation_explicitThreadId_returnsSameId() {
        String requested = "my-explicit-thread";
        var result = manager.startConversation("Hello", Map.of(), requested);
        assertEquals(requested, result.threadId());
    }

    @Test
    void continueConversation_appendsMessagesAndMaintainsState() {
        String threadId = "test-thread-" + System.nanoTime();
        manager.startConversation("Hi there", Map.of(), threadId);

        var state = manager.continueConversation(threadId, "Tell me about history");

        assertTrue(state.messages().size() >= 4,
                "Expected at least 4 messages after 2 turns");
        assertEquals(WorkflowStatus.AWAITING_INPUT, state.status());
    }

    @Test
    void getState_returnsCheckpointedState() {
        String threadId = "read-back-" + System.nanoTime();
        manager.startConversation("Test message", Map.of("source", "test"), threadId);

        var readBack = manager.getState(threadId);

        assertNotNull(readBack);
        assertFalse(readBack.messages().isEmpty());
    }

    @Test
    void listConversations_includesStartedThreads() {
        String id1 = "list-t1-" + System.nanoTime();
        String id2 = "list-t2-" + System.nanoTime();
        manager.startConversation("msg1", Map.of(), id1);
        manager.startConversation("msg2", Map.of(), id2);

        var list = manager.listThreads();

        var ids = list.stream().map(m -> m.get("threadId").toString()).toList();
        assertTrue(ids.contains(id1));
        assertTrue(ids.contains(id2));
    }

    @Test
    void cancelConversation_removesThread() {
        String threadId = "cancel-me-" + System.nanoTime();
        manager.startConversation("I will be cancelled", Map.of(), threadId);

        manager.cancelThread(threadId);

        assertThrows(NoSuchElementException.class,
                () -> manager.getState(threadId));
    }

    // -----------------------------------------------------------------------
    // Error / validation tests
    // -----------------------------------------------------------------------

    @Test
    void startConversation_blankMessage_graphRecordsError() {
        var result = manager.startConversation("   ", Map.of(), null);
        assertFalse(result.threadId().isBlank(), "threadId must still be returned even on graph error");
        assertEquals(WorkflowStatus.FAILED, result.state().status());
        assertTrue(result.state().error().isPresent());
    }

    @Test
    void startConversation_duplicateThreadId_throwsIllegalArgument() {
        String threadId = "dup-" + System.nanoTime();
        manager.startConversation("first", Map.of(), threadId);

        assertThrows(IllegalArgumentException.class,
                () -> manager.startConversation("second", Map.of(), threadId));
    }

    @Test
    void continueConversation_unknownThread_throwsNoSuchElement() {
        assertThrows(NoSuchElementException.class,
                () -> manager.continueConversation("nonexistent-thread", "hello"));
    }

    @Test
    void cancelConversation_unknownThread_throwsNoSuchElement() {
        assertThrows(NoSuchElementException.class,
                () -> manager.cancelThread("ghost-thread"));
    }
}
