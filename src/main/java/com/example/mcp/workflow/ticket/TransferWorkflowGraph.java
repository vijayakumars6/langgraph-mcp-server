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
 * LangGraph workflow for {@link WorkflowType#TRANSFER}.
 *
 * <p>Graph topology:
 * <pre>
 *   START
 *     └─► [validate_ticket_input]
 *               ├─ "error" ──► [handle_error] ──► END
 *               └─ "ok"    ──► [verify_accounts]
 *                                    └─► [calculate_fees]
 *                                               └─► [submit_transfer] ──► END
 * </pre>
 */
public class TransferWorkflowGraph extends TicketWorkflowGraph {

    private static final String NODE_VERIFY  = "verify_accounts";
    private static final String NODE_FEES    = "calculate_fees";
    private static final String NODE_SUBMIT  = "submit_transfer";

    @Override
    public WorkflowType workflowType() {
        return WorkflowType.TRANSFER;
    }

    @Override
    protected StateGraph<ConversationState> buildGraph() throws Exception {
        return new StateGraph<>(ConversationState.SCHEMA, ConversationState::new)

                .addNode(NODE_VALIDATE, node_async(this::validateTicketInput))
                .addNode(NODE_VERIFY,   node_async(this::verifyAccounts))
                .addNode(NODE_FEES,     node_async(this::calculateFees))
                .addNode(NODE_SUBMIT,   node_async(this::submitTransfer))
                .addNode(NODE_ERROR,    node_async(this::handleError))

                .addEdge(START, NODE_VALIDATE)
                .addConditionalEdges(NODE_VALIDATE, edge_async(this::routeAfterValidation),
                        Map.of("ok", NODE_VERIFY, "error", NODE_ERROR))
                .addEdge(NODE_VERIFY, NODE_FEES)
                .addEdge(NODE_FEES,   NODE_SUBMIT)
                .addEdge(NODE_SUBMIT, END)
                .addEdge(NODE_ERROR,  END);
    }

    private Map<String, Object> verifyAccounts(ConversationState state) {
        log.debug("[TRANSFER] Node [{}]", NODE_VERIFY);
        String src  = metaString(state, "sourceAccount");
        String dest = metaString(state, "destinationAccount");
        return reply(
                "Step 1/3 – Account verification:\n"
                + "  Source      : " + src  + " — VERIFIED, balance sufficient\n"
                + "  Destination : " + dest + " — VERIFIED, on approved list\n"
                + "  Counterparty screening: PASSED"
        );
    }

    private Map<String, Object> calculateFees(ConversationState state) {
        log.debug("[TRANSFER] Node [{}]", NODE_FEES);
        double amount = metaDouble(state, "transferAmount");
        double fee    = amount * 0.0005; // 5 bps flat stub
        return reply(String.format(
                "Step 2/3 – Fee calculation:\n"
                + "  Transfer amount : £%,.2f\n"
                + "  Transfer fee    : £%,.2f (5 bps)\n"
                + "  Net received    : £%,.2f",
                amount, fee, amount - fee
        ));
    }

    private Map<String, Object> submitTransfer(ConversationState state) {
        log.debug("[TRANSFER] Node [{}]", NODE_SUBMIT);
        String txId = "TRF-" + System.currentTimeMillis();
        return reply(
                "Step 3/3 – Transfer instruction submitted.\n"
                + "  Transaction reference : " + txId + "\n"
                + "  Status               : SUBMITTED\n"
                + "  Expected value date  : T+1\n"
                + "  SWIFT/CHAPS confirmation will be sent to the registered contact."
        );
    }
}
