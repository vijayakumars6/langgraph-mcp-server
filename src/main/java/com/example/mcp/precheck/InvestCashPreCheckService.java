package com.example.mcp.precheck;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.WorkflowType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Workflow-specific pre-checks for {@link WorkflowType#INVEST_CASH}.
 *
 * <p>Checks:
 * <ol>
 *   <li><b>investment_amount</b>    – a positive amount is supplied.</li>
 *   <li><b>cash_balance</b>         – sufficient uninvested cash exists in the portfolio.</li>
 *   <li><b>mandate_compliance</b>   – the target instrument is permitted by the investment mandate.</li>
 *   <li><b>concentration_limits</b> – the investment won't breach single-name concentration rules.</li>
 * </ol>
 */
public class InvestCashPreCheckService implements PreCheckService {

    private static final Logger log = LoggerFactory.getLogger(InvestCashPreCheckService.class);

    @Override
    public List<CheckItem> runChecks(WorkflowType workflowType, Map<String, Object> context) {
        log.debug("Running INVEST_CASH pre-checks");
        var items = new ArrayList<CheckItem>();

        items.add(checkInvestmentAmount(context));
        items.add(checkCashBalance(context));
        items.add(checkMandateCompliance(context));
        items.add(checkConcentrationLimits(context));

        return items;
    }

    // -----------------------------------------------------------------------

    private CheckItem checkInvestmentAmount(Map<String, Object> context) {
        Object raw = context.get("investmentAmount");
        if (raw == null) {
            return CheckItem.failed("investment_amount",
                    "'investmentAmount' is required for Invest Cash workflow.",
                    "Provide the amount to invest (e.g. investmentAmount: 250000).");
        }
        double amount;
        try { amount = Double.parseDouble(raw.toString()); }
        catch (NumberFormatException e) {
            return CheckItem.failed("investment_amount", "'investmentAmount' must be numeric, got: " + raw);
        }
        if (amount <= 0) {
            return CheckItem.failed("investment_amount", "'investmentAmount' must be positive.");
        }
        return CheckItem.passed("investment_amount",
                "Investment amount of " + String.format("%,.2f", amount) + " validated.");
    }

    private CheckItem checkCashBalance(Map<String, Object> context) {
        double investAmount  = parseDouble(context, "investmentAmount");
        double cashBalance   = stubCashBalance(context);

        if (cashBalance <= 0) {
            return CheckItem.failed("cash_balance",
                    "No uninvested cash is available in the portfolio.",
                    "Raise Cash first before investing.");
        }
        if (cashBalance < investAmount) {
            return CheckItem.failed("cash_balance",
                    String.format(
                            "Available cash (%.2f) is less than the investment amount (%.2f).",
                            cashBalance, investAmount),
                    "Reduce the investment amount or raise additional cash.");
        }
        return CheckItem.passed("cash_balance",
                String.format("Cash balance (%.2f) is sufficient for investment (%.2f).",
                        cashBalance, investAmount));
    }

    private CheckItem checkMandateCompliance(Map<String, Object> context) {
        // Stub: real implementation queries the mandate engine.
        String instrument = (String) context.getOrDefault("instrument", "");
        if (instrument.isBlank()) {
            return CheckItem.warning("mandate_compliance",
                    "No 'instrument' specified — mandate compliance cannot be verified pre-submission.",
                    "Provide the ISIN or instrument ID to enable pre-submission mandate check.");
        }
        // Stub: pretend the instrument is allowed.
        return CheckItem.passed("mandate_compliance",
                "Instrument '" + instrument + "' is permitted under the current investment mandate.");
    }

    private CheckItem checkConcentrationLimits(Map<String, Object> context) {
        // Stub: real implementation queries the risk engine.
        double investAmount  = parseDouble(context, "investmentAmount");
        double portfolioNav  = stubPortfolioNav(context);
        double newPct        = portfolioNav > 0 ? (investAmount / portfolioNav) * 100 : 0;

        if (newPct > 10) {
            return CheckItem.failed("concentration_limits",
                    String.format("Investment of %.1f%% of NAV breaches the 10%% single-name limit.", newPct),
                    "Reduce the investment amount or split across multiple instruments.");
        }
        if (newPct > 7) {
            return CheckItem.warning("concentration_limits",
                    String.format("Investment of %.1f%% of NAV approaches the 10%% concentration limit.", newPct));
        }
        return CheckItem.passed("concentration_limits",
                String.format("Investment of %.1f%% of NAV is within concentration limits.", newPct));
    }

    // -----------------------------------------------------------------------
    // Stubs
    // -----------------------------------------------------------------------

    private double parseDouble(Map<String, Object> ctx, String key) {
        try { return Double.parseDouble(ctx.getOrDefault(key, "0").toString()); }
        catch (Exception e) { return 0; }
    }

    private double stubCashBalance(Map<String, Object> ctx) {
        return 500_000.0;  // stub: £500 k available
    }

    private double stubPortfolioNav(Map<String, Object> ctx) {
        return 10_000_000.0; // stub: £10 m NAV
    }
}
