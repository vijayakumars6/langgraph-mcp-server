package com.example.mcp.tools;

import com.example.mcp.handler.McpResponseBuilder;
import com.example.mcp.model.PreCheckResult;
import com.example.mcp.model.WorkflowType;
import com.example.mcp.precheck.PreCheckOrchestrator;
import com.example.mcp.precheck.PendingTicketStore;
import com.example.mcp.workflow.ticket.TicketWorkflowManager;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * MCP tools for the pre-check and workflow initiation flow.
 *
 * <h2>Tool: {@code preCheck}</h2>
 * Runs the two-phase pre-check pipeline for a financial workflow request:
 * <ol>
 *   <li>Common checks (auth + system status + market hours) — always.</li>
 *   <li>Workflow-specific checks (amounts, balances, limits, mandates).</li>
 * </ol>
 * Returns a structured result with every check outcome plus a
 * {@code confirmationToken} to use with {@code initiateWorkflow}.
 * If blocked, no token is issued.
 *
 * <h2>Tool: {@code initiateWorkflow}</h2>
 * Consumes a confirmation token from {@code preCheck} and starts the
 * type-appropriate LangGraph workflow. Returns the workflow thread ID
 * and the initial workflow response.
 */
public final class PreCheckTools {

    private static final Logger log = LoggerFactory.getLogger(PreCheckTools.class);

    private final PreCheckOrchestrator orchestrator;
    private final PendingTicketStore   pendingStore;
    private final TicketWorkflowManager workflowManager;

    public PreCheckTools(
            PreCheckOrchestrator orchestrator,
            PendingTicketStore   pendingStore,
            TicketWorkflowManager workflowManager
    ) {
        this.orchestrator    = orchestrator;
        this.pendingStore    = pendingStore;
        this.workflowManager = workflowManager;
    }

    public List<SyncToolSpecification> all() {
        return List.of(preCheck(), initiateWorkflow());
    }

    // -----------------------------------------------------------------------
    // Tool 1 — preCheck
    // -----------------------------------------------------------------------

    private SyncToolSpecification preCheck() {
        String schema = """
                {
                  "type": "object",
                  "properties": {
                    "workflowType": {
                      "type": "string",
                      "enum": ["RAISE_CASH", "INVEST_CASH", "REBALANCE", "TRANSFER"],
                      "description": "The financial workflow type to be initiated."
                    },
                    "context": {
                      "type": "object",
                      "description": "Workflow-specific parameters. Required fields vary by type:\\n• RAISE_CASH: requestedBy, portfolioId, targetAmount\\n• INVEST_CASH: requestedBy, portfolioId, investmentAmount, instrument (optional)\\n• REBALANCE: requestedBy, portfolioId\\n• TRANSFER: requestedBy, sourceAccount, destinationAccount, transferAmount",
                      "additionalProperties": true
                    }
                  },
                  "required": ["workflowType", "context"]
                }
                """;

        return new SyncToolSpecification(
                new Tool("preCheck",
                        "Run common (auth + system status + market hours) and workflow-specific "
                        + "pre-checks for a financial workflow request. "
                        + "Returns check outcomes and a confirmationToken (valid 10 min) to pass to initiateWorkflow. "
                        + "If BLOCKED, no token is issued — resolve the reported issues first.",
                        schema),
                (exchange, args) -> {
                    try {
                        WorkflowType type    = parseWorkflowType(args);
                        Map<String, Object> ctx = extractContext(args);

                        log.info("Tool [preCheck] type={}", type);
                        PreCheckResult result = orchestrator.run(type, ctx);
                        return McpResponseBuilder.fromPreCheckResult(result);

                    } catch (IllegalArgumentException e) {
                        log.warn("preCheck validation error: {}", e.getMessage());
                        return McpResponseBuilder.fromError(e.getMessage());
                    } catch (Exception e) {
                        log.error("preCheck failed", e);
                        return McpResponseBuilder.fromError(e);
                    }
                }
        );
    }

    // -----------------------------------------------------------------------
    // Tool 2 — initiateWorkflow
    // -----------------------------------------------------------------------

    private SyncToolSpecification initiateWorkflow() {
        String schema = """
                {
                  "type": "object",
                  "properties": {
                    "confirmationToken": {
                      "type": "string",
                      "description": "The token returned by preCheck (expires in 10 min)."
                    },
                    "confirmed": {
                      "type": "boolean",
                      "description": "Must be true to proceed. Pass false to abort without consuming the token."
                    },
                    "notes": {
                      "type": "string",
                      "description": "Optional operator notes to attach to the workflow request."
                    }
                  },
                  "required": ["confirmationToken", "confirmed"]
                }
                """;

        return new SyncToolSpecification(
                new Tool("initiateWorkflow",
                        "Confirm and initiate a financial workflow that has passed preCheck. "
                        + "Consumes the confirmationToken (single-use). "
                        + "Returns a workflowThreadId for use with continue_conversation / get_conversation_state.",
                        schema),
                (exchange, args) -> {
                    String token = null;
                    try {
                        token = requireString(args, "confirmationToken");

                        Object confirmedVal = args.get("confirmed");
                        boolean confirmed = confirmedVal instanceof Boolean b ? b
                                : Boolean.parseBoolean(String.valueOf(confirmedVal));

                        if (!confirmed) {
                            return McpResponseBuilder.ok(
                                    "Workflow initiation aborted by operator. "
                                    + "The confirmationToken has NOT been consumed.");
                        }

                        String notes = (String) args.getOrDefault("notes", "");

                        final String finalToken = token;
                        log.info("Tool [initiateWorkflow] consuming token={}", finalToken);

                        var pending = pendingStore.consume(finalToken)
                                .orElseThrow(() -> new NoSuchElementException(
                                        "Confirmation token not found or already used: " + finalToken
                                        + ". Run preCheck again."));

                        if (pending.preCheckResult().isBlocked()) {
                            return McpResponseBuilder.fromError(
                                    "Cannot initiate a BLOCKED workflow. Run preCheck to see the blocking issues.");
                        }

                        String threadId = UUID.randomUUID().toString();
                        var state = workflowManager.startWorkflow(
                                threadId,
                                pending.workflowType(),
                                pending.context(),
                                notes
                        );

                        return McpResponseBuilder.fromWorkflowState(threadId, pending.workflowType(), state);

                    } catch (NoSuchElementException e) {
                        return McpResponseBuilder.fromError(e.getMessage());
                    } catch (IllegalStateException e) {
                        // expired token
                        return McpResponseBuilder.fromError(e.getMessage());
                    } catch (IllegalArgumentException e) {
                        return McpResponseBuilder.fromError(e.getMessage());
                    } catch (Exception e) {
                        log.error("initiateWorkflow failed for token={}", token, e);
                        return McpResponseBuilder.fromError(e);
                    }
                }
        );
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private static WorkflowType parseWorkflowType(Map<String, Object> args) {
        String raw = requireString(args, "workflowType");
        try {
            return WorkflowType.valueOf(raw.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Unknown workflowType '" + raw + "'. Valid values: "
                    + Arrays.toString(WorkflowType.values()));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> extractContext(Map<String, Object> args) {
        Object ctx = args.get("context");
        if (ctx == null) return Map.of();
        if (ctx instanceof Map<?, ?> m) return (Map<String, Object>) m;
        throw new IllegalArgumentException("'context' must be a JSON object.");
    }

    private static String requireString(Map<String, Object> args, String key) {
        Object val = args.get(key);
        if (val == null || val.toString().isBlank()) {
            throw new IllegalArgumentException("Parameter '" + key + "' is required.");
        }
        return val.toString().trim();
    }
}
