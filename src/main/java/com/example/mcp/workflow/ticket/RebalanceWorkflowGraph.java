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
 * LangGraph workflow for {@link WorkflowType#REBALANCE}.
 *
 * <p>Graph topology:
 * <pre>
 *   START
 *     └─► [validate_ticket_input]
 *               ├─ "error" ──► [handle_error] ──► END
 *               └─ "ok"    ──► [calculate_drift]
 *                                    └─► [generate_trade_list]
 *                                               └─► [submit_rebalance_orders] ──► END
 * </pre>
 */
public class RebalanceWorkflowGraph extends TicketWorkflowGraph {

    private static final String NODE_DRIFT    = "calculate_drift";
    private static final String NODE_TRADES   = "generate_trade_list";
    private static final String NODE_SUBMIT   = "submit_rebalance_orders";

    @Override
    public WorkflowType workflowType() {
        return WorkflowType.REBALANCE;
    }

    @Override
    protected StateGraph<ConversationState> buildGraph() throws Exception {
        return new StateGraph<>(ConversationState.SCHEMA, ConversationState::new)

                .addNode(NODE_VALIDATE, node_async(this::validateTicketInput))
                .addNode(NODE_DRIFT,    node_async(this::calculateDrift))
                .addNode(NODE_TRADES,   node_async(this::generateTradeList))
                .addNode(NODE_SUBMIT,   node_async(this::submitRebalanceOrders))
                .addNode(NODE_ERROR,    node_async(this::handleError))

                .addEdge(START, NODE_VALIDATE)
                .addConditionalEdges(NODE_VALIDATE, edge_async(this::routeAfterValidation),
                        Map.of("ok", NODE_DRIFT, "error", NODE_ERROR))
                .addEdge(NODE_DRIFT,  NODE_TRADES)
                .addEdge(NODE_TRADES, NODE_SUBMIT)
                .addEdge(NODE_SUBMIT, END)
                .addEdge(NODE_ERROR,  END);
    }

    private Map<String, Object> calculateDrift(ConversationState state) {
        log.debug("[REBALANCE] Node [{}]", NODE_DRIFT);
        return reply(
                "Step 1/3 – Drift analysis:\n"
                + "  AAPL  : target 30%, current 35.2%  → drift +5.2%\n"
                + "  MSFT  : target 25%, current 21.8%  → drift -3.2%\n"
                + "  BONDS : target 20%, current 17.5%  → drift -2.5%\n"
                + "  CASH  : target  5%, current  8.1%  → drift +3.1%\n"
                + "  Max absolute drift: 5.2% (threshold 1.5%)"
        );
    }

    private Map<String, Object> generateTradeList(ConversationState state) {
        log.debug("[REBALANCE] Node [{}]", NODE_TRADES);
        return reply(
                "Step 2/3 – Trade list generated:\n"
                + "  SELL AAPL  300 shares  (reduce overweight)\n"
                + "  BUY  MSFT  180 shares  (build underweight)\n"
                + "  BUY  AGG   120 units   (build bond underweight)\n"
                + "  Estimated cost: 18.5 bps | Net impact: +0.2 bps alpha"
        );
    }

    private Map<String, Object> submitRebalanceOrders(ConversationState state) {
        log.debug("[REBALANCE] Node [{}]", NODE_SUBMIT);
        String orderId = "RB-" + System.currentTimeMillis();
        return reply(
                "Step 3/3 – Rebalance orders submitted.\n"
                + "  Workflow reference : " + orderId + "\n"
                + "  Status            : PENDING_EXECUTION\n"
                + "  3 orders across 3 instruments, expected T+2 settlement."
        );
    }
}
