package com.example.mcp.ticket;

import com.example.mcp.model.CheckStatus;
import com.example.mcp.model.PreCheckResult;
import com.example.mcp.model.WorkflowType;
import com.example.mcp.precheck.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for the full pre-check pipeline.
 * Uses the real service implementations (no mocking).
 */
class PreCheckOrchestratorTest {

    private PreCheckOrchestrator orchestrator;
    private PendingTicketStore   store;

    @BeforeEach
    void setUp() {
        store        = new PendingTicketStore();
        orchestrator = new PreCheckOrchestrator(
                new CommonPreCheckService(),
                new PreCheckRegistry(),
                store
        );
    }

    // -----------------------------------------------------------------------
    // RAISE_CASH
    // -----------------------------------------------------------------------

    @Test
    void raiseCash_validContext_returnsReadyOrWarning() {
        var ctx = Map.<String, Object>of(
                "requestedBy", "trader.jane",
                "portfolioId", "PORT-001",
                "targetAmount", "200000"
        );

        PreCheckResult result = orchestrator.run(WorkflowType.RAISE_CASH, ctx);

        assertNotNull(result);
        assertFalse(result.isBlocked(), "Should not be blocked for valid context");
        assertFalse(result.confirmationToken().isBlank(), "Token must be set when not blocked");

        // Verify common checks ran
        boolean hasAuthCheck = result.checkItems().stream()
                .anyMatch(i -> i.name().equals("auth_check") && i.status() == CheckStatus.PASSED);
        assertTrue(hasAuthCheck, "auth_check should pass");
    }

    @Test
    void raiseCash_missingRequestedBy_blocksOnAuth() {
        var ctx = Map.<String, Object>of(
                "portfolioId", "PORT-001",
                "targetAmount", "200000"
        );

        PreCheckResult result = orchestrator.run(WorkflowType.RAISE_CASH, ctx);

        assertTrue(result.isBlocked(), "Should be blocked when requestedBy is missing");
        assertNull(result.confirmationToken().equals("PENDING") ? null : result.confirmationToken(),
                "No real token should be issued when blocked");

        boolean authFailed = result.checkItems().stream()
                .anyMatch(i -> i.name().equals("auth_check") && i.status() == CheckStatus.FAILED);
        assertTrue(authFailed);
    }

    @Test
    void raiseCash_missingTargetAmount_blocksOnWorkflowCheck() {
        var ctx = Map.<String, Object>of(
                "requestedBy", "trader.jane",
                "portfolioId", "PORT-001"
                // targetAmount intentionally omitted
        );

        PreCheckResult result = orchestrator.run(WorkflowType.RAISE_CASH, ctx);

        assertTrue(result.isBlocked());
        boolean cashTargetFailed = result.checkItems().stream()
                .anyMatch(i -> i.name().equals("cash_target") && i.status() == CheckStatus.FAILED);
        assertTrue(cashTargetFailed, "cash_target check should fail when targetAmount is missing");
    }

    // -----------------------------------------------------------------------
    // INVEST_CASH
    // -----------------------------------------------------------------------

    @Test
    void investCash_validContext_returnsReadyOrWarning() {
        var ctx = Map.<String, Object>of(
                "requestedBy",     "pm.john",
                "portfolioId",     "PORT-002",
                "investmentAmount","100000",
                "instrument",      "AAPL"
        );

        PreCheckResult result = orchestrator.run(WorkflowType.INVEST_CASH, ctx);

        assertNotNull(result);
        assertFalse(result.isBlocked());
        assertFalse(result.checkItems().isEmpty());
    }

    @Test
    void investCash_noInstrument_warnsButDoesNotBlock() {
        var ctx = Map.<String, Object>of(
                "requestedBy",     "pm.john",
                "portfolioId",     "PORT-002",
                "investmentAmount","100000"
                // instrument omitted
        );

        PreCheckResult result = orchestrator.run(WorkflowType.INVEST_CASH, ctx);

        assertFalse(result.isBlocked(), "Missing instrument should warn, not block");
        boolean mandateWarning = result.checkItems().stream()
                .anyMatch(i -> i.name().equals("mandate_compliance") && i.status() == CheckStatus.WARNING);
        assertTrue(mandateWarning, "mandate_compliance should warn when no instrument given");
    }

    // -----------------------------------------------------------------------
    // Token lifecycle
    // -----------------------------------------------------------------------

    @Test
    void token_isStoredAfterSuccessfulPreCheck() {
        var ctx = Map.<String, Object>of(
                "requestedBy",  "admin",
                "portfolioId",  "PORT-003",
                "targetAmount", "50000"
        );

        PreCheckResult result = orchestrator.run(WorkflowType.RAISE_CASH, ctx);
        assertFalse(result.isBlocked());

        // Token should be peekable in the store
        var pending = store.peek(result.confirmationToken());
        assertTrue(pending.isPresent(), "Pending ticket must be in the store");
        assertEquals(WorkflowType.RAISE_CASH, pending.get().workflowType());
    }

    @Test
    void token_notStoredWhenBlocked() {
        // No requestedBy → blocked at auth_check
        var ctx = Map.<String, Object>of("portfolioId", "PORT-001", "targetAmount", "100");

        PreCheckResult result = orchestrator.run(WorkflowType.RAISE_CASH, ctx);
        assertTrue(result.isBlocked());

        // The "PENDING" placeholder token should not be in the store
        var pending = store.peek("PENDING");
        assertFalse(pending.isPresent(), "Blocked results must not be stored");
    }

    // -----------------------------------------------------------------------
    // All workflow types compile and run without exception
    // -----------------------------------------------------------------------

    @Test
    void allWorkflowTypes_runWithoutException() {
        var raiseCashCtx = Map.<String, Object>of("requestedBy","u1","portfolioId","P1","targetAmount","1000");
        var investCtx    = Map.<String, Object>of("requestedBy","u1","portfolioId","P1","investmentAmount","1000");
        var rebalCtx     = Map.<String, Object>of("requestedBy","u1","portfolioId","P1");
        var transferCtx  = Map.<String, Object>of("requestedBy","u1","sourceAccount","A1","destinationAccount","A2","transferAmount","1000");

        assertDoesNotThrow(() -> orchestrator.run(WorkflowType.RAISE_CASH,  raiseCashCtx));
        assertDoesNotThrow(() -> orchestrator.run(WorkflowType.INVEST_CASH, investCtx));
        assertDoesNotThrow(() -> orchestrator.run(WorkflowType.REBALANCE,   rebalCtx));
        assertDoesNotThrow(() -> orchestrator.run(WorkflowType.TRANSFER,    transferCtx));
    }
}
