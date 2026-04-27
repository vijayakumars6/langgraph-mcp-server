package com.example.mcp.precheck;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.PreCheckResult;
import com.example.mcp.model.WorkflowType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Orchestrates the full pre-check pipeline for a workflow request.
 *
 * <p>Execution order:
 * <ol>
 *   <li>Common checks ({@link CommonPreCheckService}) — always first.</li>
 *   <li>Workflow-specific checks (from {@link PreCheckRegistry}) — run only if
 *       common checks did not produce a blocking failure.</li>
 * </ol>
 *
 * <p>If the common checks block, workflow-specific checks are skipped entirely
 * (no point checking business rules when auth or systems are down).
 *
 * <p>On success, the result is stored in {@link PendingTicketStore} and the
 * caller receives a single-use confirmation token.
 */
public class PreCheckOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(PreCheckOrchestrator.class);

    private final CommonPreCheckService  commonChecks;
    private final PreCheckRegistry       registry;
    private final PendingTicketStore     store;

    public PreCheckOrchestrator(
            CommonPreCheckService commonChecks,
            PreCheckRegistry      registry,
            PendingTicketStore    store
    ) {
        this.commonChecks = commonChecks;
        this.registry     = registry;
        this.store        = store;
    }

    /**
     * Runs the full pre-check pipeline and returns a {@link PreCheckResult}.
     *
     * <p>If the result is not blocked, a confirmation token is embedded in the
     * result and stored in the {@link PendingTicketStore}.
     *
     * @param workflowType  type of financial workflow being requested
     * @param context       caller-supplied parameters
     * @return aggregated pre-check result (may be BLOCKED, READY_WITH_WARNINGS, or READY)
     */
    public PreCheckResult run(WorkflowType workflowType, Map<String, Object> context) {
        log.info("Running pre-checks for workflow [{}]", workflowType);

        var allItems = new ArrayList<CheckItem>();

        // ---- Phase 1: common checks ----------------------------------------
        List<CheckItem> commonItems = commonChecks.runChecks(workflowType, context);
        allItems.addAll(commonItems);

        boolean commonBlocked = commonItems.stream().anyMatch(CheckItem::isBlocking);

        // ---- Phase 2: workflow-specific checks (skip if common is blocked) --
        if (commonBlocked) {
            log.warn("Common pre-checks blocked for [{}] — skipping workflow-specific checks", workflowType);
            allItems.add(CheckItem.skipped(
                    workflowType.name().toLowerCase() + "_checks",
                    "Skipped because common pre-checks are blocking."
            ));
        } else {
            List<CheckItem> workflowItems = registry.forType(workflowType)
                    .runChecks(workflowType, context);
            allItems.addAll(workflowItems);
        }

        // ---- Assemble result & store token ----------------------------------
        // Generate a placeholder token first (needed by PreCheckResult.build).
        // The real token comes from the store after we build the result.
        String tempToken = "PENDING";
        PreCheckResult tempResult = PreCheckResult.build(tempToken, workflowType, allItems, context);

        if (tempResult.isBlocked()) {
            // Blocked tickets are not stored — no confirmation is possible.
            log.info("Pre-check BLOCKED for [{}]: {}", workflowType, tempResult.blockedReason());
            return tempResult;
        }

        // Store and return result with the real token.
        String token  = store.store(workflowType, context, tempResult);
        PreCheckResult final_ = PreCheckResult.build(token, workflowType, allItems, context);
        log.info("Pre-check {} for [{}], token={}", final_.overallStatus(), workflowType, token);
        return final_;
    }
}
