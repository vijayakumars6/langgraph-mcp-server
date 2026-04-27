package com.example.mcp.model;

/**
 * Financial workflow request types.
 *
 * <p>Each type drives a distinct pre-check set and a distinct LangGraph execution graph.
 * Add new enum constants here and register matching services in
 * {@link com.example.mcp.precheck.PreCheckRegistry} and
 * {@link com.example.mcp.workflow.ticket.TicketWorkflowFactory}.
 */
public enum WorkflowType {

    /** Liquidate positions to generate cash (sell-side). */
    RAISE_CASH(
            "Raise Cash",
            "Liquidate portfolio positions to meet a cash target."
    ),

    /** Deploy available cash into investment instruments (buy-side). */
    INVEST_CASH(
            "Invest Cash",
            "Allocate available cash into securities or funds per the investment mandate."
    ),

    /** Drift-based portfolio rebalancing back to target weights. */
    REBALANCE(
            "Rebalance Portfolio",
            "Generate buy/sell trades to realign the portfolio to its target allocation."
    ),

    /** Move assets between accounts or counterparties. */
    TRANSFER(
            "Transfer Assets",
            "Transfer securities or cash between internal accounts or to a counterparty."
    );

    public final String displayName;
    public final String description;

    WorkflowType(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }
}
