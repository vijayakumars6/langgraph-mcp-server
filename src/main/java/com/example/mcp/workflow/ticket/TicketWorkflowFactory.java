package com.example.mcp.workflow.ticket;

import com.example.mcp.model.WorkflowType;

import java.util.EnumMap;
import java.util.Map;

/**
 * Creates and caches one {@link TicketWorkflowGraph} per {@link WorkflowType}.
 *
 * <p>Graph instances are expensive to build (they compile LangGraph topologies)
 * and are stateless beyond their {@link org.bsc.langgraph4j.checkpoint.MemorySaver};
 * they are safe to share across all threads of a given type.
 *
 * <p>To add a new workflow type: add a constant to {@link WorkflowType}, create a
 * subclass of {@link TicketWorkflowGraph}, and register it in {@link #registry}.
 */
public class TicketWorkflowFactory {

    private final Map<WorkflowType, TicketWorkflowGraph> registry;

    public TicketWorkflowFactory() {
        registry = new EnumMap<>(WorkflowType.class);
        registry.put(WorkflowType.RAISE_CASH,  new RaiseCashWorkflowGraph());
        registry.put(WorkflowType.INVEST_CASH, new InvestCashWorkflowGraph());
        registry.put(WorkflowType.REBALANCE,   new RebalanceWorkflowGraph());
        registry.put(WorkflowType.TRANSFER,    new TransferWorkflowGraph());
    }

    /**
     * Returns the compiled graph for the given workflow type.
     *
     * @throws IllegalArgumentException if the type has no registered graph
     */
    public TicketWorkflowGraph graphFor(WorkflowType type) {
        TicketWorkflowGraph g = registry.get(type);
        if (g == null) {
            throw new IllegalArgumentException(
                    "No workflow graph registered for type: " + type
                    + ". Register one in TicketWorkflowFactory.");
        }
        return g;
    }
}
