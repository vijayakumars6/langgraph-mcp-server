package com.example.mcp.config;

import com.example.mcp.precheck.*;
import com.example.mcp.tools.PreCheckTools;
import com.example.mcp.tools.WorkflowTools;
import com.example.mcp.workflow.ConversationGraph;
import com.example.mcp.workflow.ConversationManager;
import com.example.mcp.workflow.ticket.TicketWorkflowFactory;
import com.example.mcp.workflow.ticket.TicketWorkflowManager;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import io.modelcontextprotocol.spec.McpServerTransportProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;

/**
 * Wires the full MCP server dependency graph.
 * The transport provider is supplied by the caller so this config is
 * transport-agnostic (SSE/HTTP or STDIO).
 *
 * <h2>Tools registered (7 total)</h2>
 * <h3>General conversation</h3>
 * start_conversation, continue_conversation, get_conversation_state,
 * list_conversations, cancel_conversation
 * <h3>Financial workflow</h3>
 * <b>preCheck</b> – common + workflow-specific pre-checks → confirmationToken<br>
 * <b>initiateWorkflow</b> – consume token → start type-specific LangGraph
 */
public class McpServerConfig {

    private static final Logger log = LoggerFactory.getLogger(McpServerConfig.class);

    /**
     * Builds the {@link McpSyncServer} wired to the provided transport.
     *
     * @param transport  the MCP transport provider (SSE or STDIO)
     */
    public static McpSyncServer build(McpServerTransportProvider transport) {

        // ---- General conversation ----
        log.info("Building ConversationGraph...");
        var convGraph   = new ConversationGraph();
        var convManager = new ConversationManager(convGraph);

        // ---- Pre-check pipeline ----
        var commonChecks = new CommonPreCheckService();
        var preCheckReg  = new PreCheckRegistry();
        var pendingStore = new PendingTicketStore();
        var orchestrator = new PreCheckOrchestrator(commonChecks, preCheckReg, pendingStore);

        // ---- Ticket workflow graphs (one compiled graph per type) ----
        log.info("Building TicketWorkflowFactory...");
        var ticketFactory = new TicketWorkflowFactory();
        var ticketManager = new TicketWorkflowManager(ticketFactory);

        // ---- Assemble tools ----
        var allTools = new ArrayList<SyncToolSpecification>();
        allTools.addAll(new WorkflowTools(convManager).all());
        allTools.addAll(new PreCheckTools(orchestrator, pendingStore, ticketManager).all());

        log.info("Registering {} MCP tool(s)...", allTools.size());

        return McpServer.sync(transport)
                .serverInfo("langgraph-mcp-server", "1.0.0")
                .capabilities(ServerCapabilities.builder().tools(true).build())
                .tools(allTools)
                .build();
    }
}
