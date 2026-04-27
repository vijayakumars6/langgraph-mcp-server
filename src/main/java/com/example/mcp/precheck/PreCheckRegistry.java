package com.example.mcp.precheck;

import com.example.mcp.model.WorkflowType;

import java.util.EnumMap;
import java.util.Map;

/**
 * Maps each {@link WorkflowType} to its workflow-specific {@link PreCheckService}.
 *
 * <p>To add a new workflow type:
 * <ol>
 *   <li>Add a constant to {@link WorkflowType}.</li>
 *   <li>Create a new {@link PreCheckService} implementation.</li>
 *   <li>Register it in {@link #registry} below.</li>
 * </ol>
 */
public class PreCheckRegistry {

    private final Map<WorkflowType, PreCheckService> registry;

    public PreCheckRegistry() {
        registry = new EnumMap<>(WorkflowType.class);
        registry.put(WorkflowType.RAISE_CASH,      new RaiseCashPreCheckService());
        registry.put(WorkflowType.INVEST_CASH,     new InvestCashPreCheckService());
        registry.put(WorkflowType.REBALANCE,       new RebalancePreCheckService());
        registry.put(WorkflowType.TRANSFER,        new TransferPreCheckService());
    }

    /**
     * Returns the workflow-specific pre-check service for the given type.
     *
     * @throws IllegalArgumentException if no service is registered for the type
     */
    public PreCheckService forType(WorkflowType type) {
        PreCheckService svc = registry.get(type);
        if (svc == null) {
            throw new IllegalArgumentException(
                    "No pre-check service registered for workflow type: " + type
                    + ". Register one in PreCheckRegistry.");
        }
        return svc;
    }
}
