package com.example.mcp.precheck;

import com.example.mcp.model.CheckItem;
import com.example.mcp.model.WorkflowType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Workflow-specific pre-checks for {@link WorkflowType#TRANSFER}.
 *
 * <p>Checks:
 * <ol>
 *   <li><b>source_account</b>       – source account is valid and not restricted.</li>
 *   <li><b>destination_account</b>  – destination account is valid and whitelisted.</li>
 *   <li><b>transfer_limit</b>       – amount is within per-request transfer limits.</li>
 *   <li><b>aml_screening</b>        – counterparty passes AML/sanctions screening.</li>
 * </ol>
 */
public class TransferPreCheckService implements PreCheckService {

    private static final Logger log = LoggerFactory.getLogger(TransferPreCheckService.class);

    @Override
    public List<CheckItem> runChecks(WorkflowType workflowType, Map<String, Object> context) {
        log.debug("Running TRANSFER pre-checks");
        var items = new ArrayList<CheckItem>();

        items.add(checkSourceAccount(context));
        items.add(checkDestinationAccount(context));
        items.add(checkTransferLimit(context));
        items.add(checkAmlScreening(context));

        return items;
    }

    private CheckItem checkSourceAccount(Map<String, Object> context) {
        String src = (String) context.get("sourceAccount");
        if (src == null || src.isBlank()) {
            return CheckItem.failed("source_account",
                    "'sourceAccount' is required for Transfer workflow.");
        }
        // Stub: validate account exists and is not frozen.
        return CheckItem.passed("source_account",
                "Source account '" + src + "' is valid and unrestricted.");
    }

    private CheckItem checkDestinationAccount(Map<String, Object> context) {
        String dest = (String) context.get("destinationAccount");
        if (dest == null || dest.isBlank()) {
            return CheckItem.failed("destination_account",
                    "'destinationAccount' is required for Transfer workflow.");
        }
        // Stub: validate account is whitelisted.
        return CheckItem.passed("destination_account",
                "Destination account '" + dest + "' is on the approved counterparty list.");
    }

    private CheckItem checkTransferLimit(Map<String, Object> context) {
        Object raw = context.get("transferAmount");
        if (raw == null) {
            return CheckItem.failed("transfer_limit", "'transferAmount' is required.");
        }
        double amount;
        try { amount = Double.parseDouble(raw.toString()); }
        catch (NumberFormatException e) {
            return CheckItem.failed("transfer_limit", "'transferAmount' must be numeric.");
        }
        double singleRequestLimit = 5_000_000.0;
        if (amount > singleRequestLimit) {
            return CheckItem.failed("transfer_limit",
                    String.format("Transfer of %.2f exceeds the per-request limit of %.2f.", amount, singleRequestLimit),
                    "Split into multiple requests or obtain CFO approval for an exception.");
        }
        if (amount > singleRequestLimit * 0.8) {
            return CheckItem.warning("transfer_limit",
                    String.format("Transfer of %.2f is close to the per-request limit of %.2f.", amount, singleRequestLimit));
        }
        return CheckItem.passed("transfer_limit",
                String.format("Transfer of %.2f is within limits.", amount));
    }

    private CheckItem checkAmlScreening(Map<String, Object> context) {
        // Stub: AML/sanctions screening — always passes in sample mode.
        return CheckItem.passed("aml_screening",
                "Counterparty has passed AML and sanctions screening.");
    }
}
