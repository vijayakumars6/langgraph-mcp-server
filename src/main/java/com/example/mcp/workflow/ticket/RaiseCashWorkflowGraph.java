package com.example.mcp.workflow.ticket;

import com.example.mcp.model.ConversationState;
import com.example.mcp.model.WorkflowType;
import org.bsc.langgraph4j.StateGraph;

import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/**
 * LangGraph workflow for {@link WorkflowType#RAISE_CASH}.
 *
 * <p>Graph topology:
 * <pre>
 *   START
 *     └─► [validate_ticket_input]
 *               ├─ "error" ──► [handle_error] ──► END
 *               └─ "ok"    ──► [select_securities]
 *                                    └─► [calculate_quantities]
 *                                               └─► [submit_liquidation_orders] ──► END
 * </pre>
 */
public class RaiseCashWorkflowGraph extends TicketWorkflowGraph {

    private static final String NODE_SELECT    = "select_securities";
    private static final String NODE_CALCULATE = "calculate_quantities";
    private static final String NODE_SUBMIT    = "submit_liquidation_orders";

    @Override
    public WorkflowType workflowType() {
        return WorkflowType.RAISE_CASH;
    }

    @Override
    protected StateGraph<ConversationState> buildGraph() throws Exception {
        return new StateGraph<>(ConversationState.SCHEMA, ConversationState::new)

                // --- Nodes ---
                .addNode(NODE_VALIDATE, node_async(this::validateTicketInput))
                .addNode(NODE_SELECT,   node_async(this::selectSecurities))
                .addNode(NODE_CALCULATE,node_async(this::calculateQuantities))
                .addNode(NODE_SUBMIT,   node_async(this::submitLiquidationOrders))
                .addNode(NODE_ERROR,    node_async(this::handleError))

                // --- Edges ---
                .addEdge(START, NODE_VALIDATE)
                .addConditionalEdges(NODE_VALIDATE, edge_async(this::routeAfterValidation),
                        Map.of("ok", NODE_SELECT, "error", NODE_ERROR))
                .addEdge(NODE_SELECT,    NODE_CALCULATE)
                .addEdge(NODE_CALCULATE, NODE_SUBMIT)
                .addEdge(NODE_SUBMIT,    END)
                .addEdge(NODE_ERROR,     END);
    }

    // -----------------------------------------------------------------------
    // Workflow-specific nodes
    // -----------------------------------------------------------------------

    private Map<String, Object> selectSecurities(ConversationState state) {
        log.debug("[RAISE_CASH] Node [{}]", NODE_SELECT);
        double target    = metaDouble(state, "targetAmount");
        String portfolio = metaString(state, "portfolioId");

        // Stub: real impl queries the position service and ranks by liquidity.
        String summary = String.format(
                "Selected positions from portfolio '%s' to raise %.2f:\n"
                + "  • AAPL  – 200 shares @ ~£175 = £35,000\n"
                + "  • MSFT  – 150 shares @ ~£380 = £57,000\n"
                + "  • (+ additional positions as required)",
                portfolio, target);

        return reply("Step 1/3 – Securities selected for liquidation:\n" + summary);
    }

    private Map<String, Object> calculateQuantities(ConversationState state) {
        log.debug("[RAISE_CASH] Node [{}]", NODE_CALCULATE);

        // Stub: real impl accounts for market impact, commission, and partial fills.
        return reply(
                "Step 2/3 – Quantities calculated:\n"
                + "  Gross proceeds target : £500,000\n"
                + "  Estimated commission  : £1,250 (25 bps)\n"
                + "  Net cash to be raised : £498,750\n"
                + "  Orders: 4 sell orders across 3 securities."
        );
    }

    private Map<String, Object> submitLiquidationOrders(ConversationState state) {
        log.debug("[RAISE_CASH] Node [{}]", NODE_SUBMIT);

        // Stub: real impl sends orders to the OMS and returns order references.
        String orderId = "RC-" + System.currentTimeMillis();
        return reply(
                "Step 3/3 – Liquidation orders submitted to OMS.\n"
                + "  Workflow reference : " + orderId + "\n"
                + "  Status            : PENDING_EXECUTION\n"
                + "  Expected settlement: T+2\n\n"
                + "Use continue_conversation to check execution status."
        );
    }
}
