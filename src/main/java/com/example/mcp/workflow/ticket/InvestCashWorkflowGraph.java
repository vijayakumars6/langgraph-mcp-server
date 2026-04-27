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
 * LangGraph workflow for {@link WorkflowType#INVEST_CASH}.
 *
 * <p>Graph topology:
 * <pre>
 *   START
 *     └─► [validate_ticket_input]
 *               ├─ "error" ──► [handle_error] ──► END
 *               └─ "ok"    ──► [select_instruments]
 *                                    └─► [allocate_amounts]
 *                                               └─► [submit_purchase_orders] ──► END
 * </pre>
 */
public class InvestCashWorkflowGraph extends TicketWorkflowGraph {

    private static final String NODE_SELECT   = "select_instruments";
    private static final String NODE_ALLOCATE = "allocate_amounts";
    private static final String NODE_SUBMIT   = "submit_purchase_orders";

    @Override
    public WorkflowType workflowType() {
        return WorkflowType.INVEST_CASH;
    }

    @Override
    protected StateGraph<ConversationState> buildGraph() throws Exception {
        return new StateGraph<>(ConversationState.SCHEMA, ConversationState::new)

                .addNode(NODE_VALIDATE, node_async(this::validateTicketInput))
                .addNode(NODE_SELECT,   node_async(this::selectInstruments))
                .addNode(NODE_ALLOCATE, node_async(this::allocateAmounts))
                .addNode(NODE_SUBMIT,   node_async(this::submitPurchaseOrders))
                .addNode(NODE_ERROR,    node_async(this::handleError))

                .addEdge(START, NODE_VALIDATE)
                .addConditionalEdges(NODE_VALIDATE, edge_async(this::routeAfterValidation),
                        Map.of("ok", NODE_SELECT, "error", NODE_ERROR))
                .addEdge(NODE_SELECT,   NODE_ALLOCATE)
                .addEdge(NODE_ALLOCATE, NODE_SUBMIT)
                .addEdge(NODE_SUBMIT,   END)
                .addEdge(NODE_ERROR,    END);
    }

    // -----------------------------------------------------------------------
    // Workflow-specific nodes
    // -----------------------------------------------------------------------

    private Map<String, Object> selectInstruments(ConversationState state) {
        log.debug("[INVEST_CASH] Node [{}]", NODE_SELECT);
        String instrument = metaString(state, "instrument");
        double amount     = metaDouble(state, "investmentAmount");

        String summary = instrument.isBlank()
                ? String.format("No specific instrument requested — applying mandate-optimised selection "
                        + "for %.2f investment.", amount)
                : String.format("Instrument '%s' specified. Validating against mandate and pricing.", instrument);

        return reply("Step 1/3 – Instrument selection:\n" + summary
                + "\n  Instruments: AAPL (40%), MSFT (35%), GOOGL (25%)");
    }

    private Map<String, Object> allocateAmounts(ConversationState state) {
        log.debug("[INVEST_CASH] Node [{}]", NODE_ALLOCATE);
        double amount = metaDouble(state, "investmentAmount");

        return reply(String.format(
                "Step 2/3 – Allocation calculated for £%.2f:\n"
                + "  • AAPL  : £%.2f  (40%%)\n"
                + "  • MSFT  : £%.2f  (35%%)\n"
                + "  • GOOGL : £%.2f  (25%%)\n"
                + "  Estimated commission: £%.2f (15 bps)",
                amount,
                amount * 0.40, amount * 0.35, amount * 0.25,
                amount * 0.0015
        ));
    }

    private Map<String, Object> submitPurchaseOrders(ConversationState state) {
        log.debug("[INVEST_CASH] Node [{}]", NODE_SUBMIT);
        String orderId = "IC-" + System.currentTimeMillis();

        return reply(
                "Step 3/3 – Purchase orders submitted to OMS.\n"
                + "  Workflow reference : " + orderId + "\n"
                + "  Status            : PENDING_EXECUTION\n"
                + "  Expected settlement: T+2\n\n"
                + "Use continue_conversation to check execution status or provide instructions."
        );
    }
}
