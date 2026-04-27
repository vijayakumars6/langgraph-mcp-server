package com.example.mcp.ticket;

import com.example.mcp.model.WorkflowStatus;
import com.example.mcp.model.WorkflowType;
import com.example.mcp.workflow.ticket.TicketWorkflowFactory;
import com.example.mcp.workflow.ticket.TicketWorkflowManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for {@link TicketWorkflowManager} covering all four workflow types.
 * Each test runs the full LangGraph execution path with the real compiled graph.
 */
class TicketWorkflowManagerTest {

    private TicketWorkflowManager manager;

    @BeforeEach
    void setUp() {
        manager = new TicketWorkflowManager(new TicketWorkflowFactory());
    }

    // -----------------------------------------------------------------------
    // RAISE_CASH workflow
    // -----------------------------------------------------------------------

    @Test
    void raiseCash_startWorkflow_executesAllNodes() {
        String threadId = UUID.randomUUID().toString();
        var ctx = Map.<String, Object>of(
                "portfolioId",  "PORT-001",
                "targetAmount", "500000.0"
        );

        var state = manager.startWorkflow(threadId, WorkflowType.RAISE_CASH, ctx, "Urgent liquidity needed.");

        assertNotNull(state);
        // Graph runs 3 workflow nodes: select, calculate, submit → AWAITING_INPUT at end
        assertEquals(WorkflowStatus.AWAITING_INPUT, state.status());
        assertTrue(state.messages().size() >= 2, "Should have user + assistant messages");

        var last = state.lastAssistantMessage();
        assertTrue(last.isPresent());
        assertTrue(last.get().content().contains("Liquidation orders submitted"),
                "Final node response expected in last message");
    }

    // -----------------------------------------------------------------------
    // INVEST_CASH workflow
    // -----------------------------------------------------------------------

    @Test
    void investCash_startWorkflow_executesAllNodes() {
        String threadId = UUID.randomUUID().toString();
        var ctx = Map.<String, Object>of(
                "portfolioId",      "PORT-002",
                "investmentAmount", "250000.0",
                "instrument",       "AAPL"
        );

        var state = manager.startWorkflow(threadId, WorkflowType.INVEST_CASH, ctx, null);

        assertEquals(WorkflowStatus.AWAITING_INPUT, state.status());
        var last = state.lastAssistantMessage();
        assertTrue(last.isPresent());
        assertTrue(last.get().content().contains("Purchase orders submitted"));
    }

    // -----------------------------------------------------------------------
    // REBALANCE workflow
    // -----------------------------------------------------------------------

    @Test
    void rebalance_startWorkflow_executesAllNodes() {
        String threadId = UUID.randomUUID().toString();
        var ctx = Map.<String, Object>of("portfolioId", "PORT-003");

        var state = manager.startWorkflow(threadId, WorkflowType.REBALANCE, ctx, null);

        assertEquals(WorkflowStatus.AWAITING_INPUT, state.status());
        var last = state.lastAssistantMessage();
        assertTrue(last.isPresent());
        assertTrue(last.get().content().contains("Rebalance orders submitted"));
    }

    // -----------------------------------------------------------------------
    // TRANSFER workflow
    // -----------------------------------------------------------------------

    @Test
    void transfer_startWorkflow_executesAllNodes() {
        String threadId = UUID.randomUUID().toString();
        var ctx = Map.<String, Object>of(
                "sourceAccount",      "ACC-UK-001",
                "destinationAccount", "ACC-US-042",
                "transferAmount",     "1000000.0"
        );

        var state = manager.startWorkflow(threadId, WorkflowType.TRANSFER, ctx, "Monthly sweep");

        assertEquals(WorkflowStatus.AWAITING_INPUT, state.status());
        var last = state.lastAssistantMessage();
        assertTrue(last.isPresent());
        assertTrue(last.get().content().contains("Transfer instruction submitted"));
    }

    // -----------------------------------------------------------------------
    // State management
    // -----------------------------------------------------------------------

    @Test
    void getWorkflowState_returnsCheckpointedState() {
        String threadId = UUID.randomUUID().toString();
        var ctx = Map.<String, Object>of("portfolioId", "PORT-001", "targetAmount", "10000.0");

        manager.startWorkflow(threadId, WorkflowType.RAISE_CASH, ctx, null);
        var state = manager.getWorkflowState(threadId);

        assertNotNull(state);
        assertFalse(state.messages().isEmpty());
    }

    @Test
    void listWorkflowThreads_includesStartedThreads() {
        String id1 = UUID.randomUUID().toString();
        String id2 = UUID.randomUUID().toString();

        var ctx = Map.<String, Object>of("portfolioId", "P1", "targetAmount", "1000");
        manager.startWorkflow(id1, WorkflowType.RAISE_CASH,  ctx, null);
        manager.startWorkflow(id2, WorkflowType.INVEST_CASH,
                Map.of("portfolioId", "P1", "investmentAmount", "1000"), null);

        var threads = manager.listWorkflowThreads();
        var ids = threads.stream().map(m -> m.get("threadId").toString()).toList();
        assertTrue(ids.contains(id1));
        assertTrue(ids.contains(id2));
    }

    @Test
    void duplicateThreadId_throwsIllegalArgument() {
        String threadId = UUID.randomUUID().toString();
        var ctx = Map.<String, Object>of("portfolioId", "P1", "targetAmount", "1000");
        manager.startWorkflow(threadId, WorkflowType.RAISE_CASH, ctx, null);

        assertThrows(IllegalArgumentException.class, () ->
                manager.startWorkflow(threadId, WorkflowType.RAISE_CASH, ctx, null));
    }

    @Test
    void unknownThread_getState_throwsNoSuchElement() {
        assertThrows(NoSuchElementException.class, () ->
                manager.getWorkflowState("nonexistent-thread"));
    }
}
