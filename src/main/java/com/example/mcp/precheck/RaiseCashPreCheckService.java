package com.example.mcp.precheck;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.WorkflowType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Workflow-specific pre-checks for {@link WorkflowType#RAISE_CASH}.
 *
 * <p>Checks:
 * <ol>
 *   <li><b>cash_target</b>      – a positive target amount is supplied.</li>
 *   <li><b>portfolio_exists</b> – the referenced portfolio is known and accessible.</li>
 *   <li><b>position_coverage</b>– liquidatable positions cover the target amount.</li>
 *   <li><b>risk_limits</b>      – liquidation stays within portfolio risk limits.</li>
 * </ol>
 *
 * <p>Replace stub implementations with real position / risk engine calls.
 */
public class RaiseCashPreCheckService implements PreCheckService {

    private static final Logger log = LoggerFactory.getLogger(RaiseCashPreCheckService.class);

    @Override
    public List<CheckItem> runChecks(WorkflowType workflowType, Map<String, Object> context) {
        log.debug("Running RAISE_CASH pre-checks");
        var items = new ArrayList<CheckItem>();

        items.add(checkCashTarget(context));
        items.add(checkPortfolioExists(context));
        items.add(checkPositionCoverage(context));
        items.add(checkRiskLimits(context));

        return items;
    }

    // -----------------------------------------------------------------------

    private CheckItem checkCashTarget(Map<String, Object> context) {
        Object rawAmount = context.get("targetAmount");
        if (rawAmount == null) {
            return CheckItem.failed("cash_target",
                    "'targetAmount' is required for Raise Cash workflow.",
                    "Provide the cash amount to raise (e.g. targetAmount: 500000).");
        }
        double amount;
        try {
            amount = Double.parseDouble(rawAmount.toString());
        } catch (NumberFormatException e) {
            return CheckItem.failed("cash_target",
                    "'targetAmount' must be a numeric value, got: " + rawAmount);
        }
        if (amount <= 0) {
            return CheckItem.failed("cash_target",
                    "'targetAmount' must be positive, got: " + amount);
        }
        return CheckItem.passed("cash_target",
                "Cash target of " + String.format("%,.2f", amount) + " validated.");
    }

    private CheckItem checkPortfolioExists(Map<String, Object> context) {
        String portfolioId = (String) context.get("portfolioId");
        if (portfolioId == null || portfolioId.isBlank()) {
            return CheckItem.failed("portfolio_exists",
                    "'portfolioId' is required.",
                    "Provide the portfolio identifier (e.g. portfolioId: \"PORT-001\").");
        }
        // Stub: replace with real portfolio lookup.
        return CheckItem.passed("portfolio_exists",
                "Portfolio '" + portfolioId + "' found and is accessible.");
    }

    private CheckItem checkPositionCoverage(Map<String, Object> context) {
        // Stub: real implementation would query the position service.
        double targetAmount       = parseAmount(context, "targetAmount");
        double liquidatableValue  = stubLiquidatableValue(context);

        if (liquidatableValue < targetAmount) {
            return CheckItem.failed("position_coverage",
                    String.format(
                            "Liquidatable position value (%.2f) is insufficient for target (%.2f).",
                            liquidatableValue, targetAmount),
                    "Reduce the target amount or add positions to the portfolio.");
        }
        if (liquidatableValue < targetAmount * 1.1) {
            return CheckItem.warning("position_coverage",
                    String.format(
                            "Liquidatable value (%.2f) is within 10%% of target (%.2f). "
                            + "Slippage may prevent full execution.",
                            liquidatableValue, targetAmount));
        }
        return CheckItem.passed("position_coverage",
                String.format("Liquidatable positions (%.2f) cover the target (%.2f).",
                        liquidatableValue, targetAmount));
    }

    private CheckItem checkRiskLimits(Map<String, Object> context) {
        // Stub: real implementation would call the risk engine.
        double targetAmount = parseAmount(context, "targetAmount");
        double portfolioNav = stubPortfolioNav(context);
        double liquidationPct = portfolioNav > 0 ? (targetAmount / portfolioNav) * 100 : 0;

        if (liquidationPct > 25) {
            return CheckItem.failed("risk_limits",
                    String.format("Liquidation of %.1f%% of portfolio NAV exceeds the 25%% single-day limit.",
                            liquidationPct),
                    "Split the request into multiple smaller tranches or obtain CAO approval.");
        }
        if (liquidationPct > 15) {
            return CheckItem.warning("risk_limits",
                    String.format("Liquidation of %.1f%% of NAV is significant. "
                            + "Manual review by the Risk team is recommended.", liquidationPct));
        }
        return CheckItem.passed("risk_limits",
                String.format("Liquidation of %.1f%% of NAV is within risk limits.", liquidationPct));
    }

    // -----------------------------------------------------------------------
    // Stubs
    // -----------------------------------------------------------------------

    private double parseAmount(Map<String, Object> ctx, String key) {
        try { return Double.parseDouble(ctx.getOrDefault(key, "0").toString()); }
        catch (Exception e) { return 0; }
    }

    private double stubLiquidatableValue(Map<String, Object> ctx) {
        return 2_000_000.0; // stub: always £2 m available
    }

    private double stubPortfolioNav(Map<String, Object> ctx) {
        return 10_000_000.0; // stub: always £10 m NAV
    }
}
