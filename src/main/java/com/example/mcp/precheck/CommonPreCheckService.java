package com.example.mcp.precheck;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.WorkflowType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Common pre-checks that run before <em>every</em> workflow type.
 *
 * <ul>
 *   <li><b>auth_check</b>   – verifies the requesting user/service is authorised
 *       for the given workflow type.</li>
 *   <li><b>system_status</b> – verifies that downstream systems (OMS, Risk, Custody)
 *       are reachable and operational.</li>
 *   <li><b>market_hours</b>  – warns (does not block) when markets are closed,
 *       so operators can decide whether to queue the request.</li>
 * </ul>
 *
 * <p>Replace the stub logic below with real IAM / health-check calls.
 */
public class CommonPreCheckService implements PreCheckService {

    private static final Logger log = LoggerFactory.getLogger(CommonPreCheckService.class);

    @Override
    public List<CheckItem> runChecks(WorkflowType workflowType, Map<String, Object> context) {
        log.debug("Running common pre-checks for workflow [{}]", workflowType);
        var items = new ArrayList<CheckItem>();

        items.add(checkAuthorization(workflowType, context));
        items.add(checkSystemStatus(context));
        items.add(checkMarketHours(context));

        return items;
    }

    // -----------------------------------------------------------------------
    // Individual checks
    // -----------------------------------------------------------------------

    private CheckItem checkAuthorization(WorkflowType workflowType, Map<String, Object> context) {
        // Stub: replace with real IAM / role-based access control call.
        String requestedBy = (String) context.getOrDefault("requestedBy", "");
        if (requestedBy.isBlank()) {
            return CheckItem.failed(
                    "auth_check",
                    "Field 'requestedBy' is required to verify authorisation.",
                    "Provide the user ID or service principal in the 'requestedBy' context field."
            );
        }
        // In production: verify the principal has the role for workflowType.
        return CheckItem.passed(
                "auth_check",
                "User '" + requestedBy + "' is authorised to submit " + workflowType.displayName + " requests."
        );
    }

    private CheckItem checkSystemStatus(Map<String, Object> context) {
        // Stub: replace with real health-check calls to OMS, Risk Engine, Custody.
        try {
            boolean omsUp      = pingSystem("OMS");
            boolean riskUp     = pingSystem("Risk Engine");
            boolean custodyUp  = pingSystem("Custody");

            if (!omsUp || !riskUp || !custodyUp) {
                String degraded = buildDegradedList(omsUp, riskUp, custodyUp);
                return CheckItem.failed(
                        "system_status",
                        "Required system(s) are offline: " + degraded,
                        "Check system health dashboards and retry after restoration."
                );
            }
            return CheckItem.passed("system_status", "OMS, Risk Engine, and Custody are all operational.");
        } catch (Exception e) {
            log.error("system_status check error", e);
            return CheckItem.failed("system_status", "System health check failed: " + e.getMessage());
        }
    }

    private CheckItem checkMarketHours(Map<String, Object> context) {
        // Non-blocking warning when markets are closed.
        ZonedDateTime now = ZonedDateTime.now(ZoneId.of("America/New_York"));
        DayOfWeek day     = now.getDayOfWeek();
        int hour          = now.getHour();

        boolean isWeekend    = day == DayOfWeek.SATURDAY || day == DayOfWeek.SUNDAY;
        boolean isMarketOpen = !isWeekend && hour >= 9 && hour < 16;

        if (!isMarketOpen) {
            return CheckItem.warning(
                    "market_hours",
                    "Markets are currently closed (" + day + " " + String.format("%02d:00 ET", hour) + "). "
                    + "The workflow will be queued for next open.",
                    "NYSE/NASDAQ hours: Mon–Fri 09:30–16:00 ET."
            );
        }
        return CheckItem.passed("market_hours", "Markets are open — orders can be executed immediately.");
    }

    // -----------------------------------------------------------------------
    // Stubs (replace with real I/O)
    // -----------------------------------------------------------------------

    /** Stub health check — always returns true in sample mode. */
    private boolean pingSystem(String systemName) {
        return true;
    }

    private String buildDegradedList(boolean oms, boolean risk, boolean custody) {
        var sb = new StringBuilder();
        if (!oms)     sb.append("OMS ");
        if (!risk)    sb.append("Risk Engine ");
        if (!custody) sb.append("Custody ");
        return sb.toString().trim();
    }
}
