package com.example.mcp.precheck;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.WorkflowType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Workflow-specific pre-checks for {@link WorkflowType#REBALANCE}.
 *
 * <p>Checks:
 * <ol>
 *   <li><b>drift_threshold</b>    – drift exceeds the minimum threshold to justify rebalancing cost.</li>
 *   <li><b>benchmark_current</b>  – the portfolio benchmark/target-weights file is current.</li>
 *   <li><b>transaction_cost</b>   – estimated transaction costs are within acceptable bounds.</li>
 * </ol>
 */
public class RebalancePreCheckService implements PreCheckService {

    private static final Logger log = LoggerFactory.getLogger(RebalancePreCheckService.class);

    @Override
    public List<CheckItem> runChecks(WorkflowType workflowType, Map<String, Object> context) {
        log.debug("Running REBALANCE pre-checks");
        var items = new ArrayList<CheckItem>();

        items.add(checkDriftThreshold(context));
        items.add(checkBenchmarkCurrent(context));
        items.add(checkTransactionCostBudget(context));

        return items;
    }

    private CheckItem checkDriftThreshold(Map<String, Object> context) {
        // Stub: real implementation queries the portfolio analytics service.
        double maxDrift = 2.3; // stub: 2.3% max drift found
        double threshold = 1.5;
        if (maxDrift < threshold) {
            return CheckItem.warning("drift_threshold",
                    String.format("Maximum drift of %.1f%% is below the rebalancing trigger of %.1f%%. "
                            + "Rebalancing may not be cost-effective.", maxDrift, threshold));
        }
        return CheckItem.passed("drift_threshold",
                String.format("Maximum drift of %.1f%% exceeds threshold of %.1f%% — rebalancing warranted.",
                        maxDrift, threshold));
    }

    private CheckItem checkBenchmarkCurrent(Map<String, Object> context) {
        // Stub: check that target-weights file was updated within the last trading day.
        return CheckItem.passed("benchmark_current",
                "Target-weight benchmark file is current (last updated: today).");
    }

    private CheckItem checkTransactionCostBudget(Map<String, Object> context) {
        // Stub: estimated cost vs budget.
        double estimatedCostBps = 18.5;
        double budgetBps = 25.0;
        if (estimatedCostBps > budgetBps) {
            return CheckItem.failed("transaction_cost",
                    String.format("Estimated transaction cost (%.1f bps) exceeds budget (%.1f bps).",
                            estimatedCostBps, budgetBps),
                    "Widen the drift tolerance or request an increased transaction cost budget.");
        }
        if (estimatedCostBps > budgetBps * 0.8) {
            return CheckItem.warning("transaction_cost",
                    String.format("Estimated cost of %.1f bps is approaching the %.1f bps budget.",
                            estimatedCostBps, budgetBps));
        }
        return CheckItem.passed("transaction_cost",
                String.format("Estimated transaction cost of %.1f bps is within the %.1f bps budget.",
                        estimatedCostBps, budgetBps));
    }
}
