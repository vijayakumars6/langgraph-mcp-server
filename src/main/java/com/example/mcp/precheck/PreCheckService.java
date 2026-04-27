package com.example.mcp.precheck;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.WorkflowType;

import java.util.List;
import java.util.Map;

/**
 * Contract for a pre-check service.
 *
 * <p>Two categories of implementors:
 * <ol>
 *   <li><b>Common</b> – {@link CommonPreCheckService}: authorization + system-status,
 *       runs before every workflow type.</li>
 *   <li><b>Workflow-specific</b> – one per {@link WorkflowType}, registered in
 *       {@link PreCheckRegistry}. Contains business-rule checks unique to that workflow.</li>
 * </ol>
 *
 * <p>Implementations must be stateless and thread-safe.
 */
public interface PreCheckService {

    /**
     * Runs all checks owned by this service.
     * Never throws — errors are captured as {@link com.example.mcp.model.CheckStatus#FAILED} items.
     *
     * @param workflowType  the type of workflow being requested
     * @param context       caller-supplied parameters (amount, portfolio, account, …)
     * @return ordered list of check outcomes
     */
    List<CheckItem> runChecks(WorkflowType workflowType, Map<String, Object> context);
}
