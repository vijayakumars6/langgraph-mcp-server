package com.example.mcp;

import com.example.mcp.config.McpServerConfig;
import com.example.mcp.server.TestUiServlet;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.server.McpSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletSseServerTransportProvider;
import org.eclipse.jetty.ee10.servlet.DefaultServlet;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.ee10.servlet.ServletHolder;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point for the LangGraph MCP Server — HTTP/SSE transport.
 *
 * <h2>Endpoints</h2>
 * <table>
 *   <tr><td>{@code GET  /sse}    </td><td>MCP SSE stream (connect here first)</td></tr>
 *   <tr><td>{@code POST /message}</td><td>MCP JSON-RPC messages</td></tr>
 *   <tr><td>{@code GET  /ui}     </td><td>Standalone browser test console</td></tr>
 * </table>
 *
 * <h2>Usage</h2>
 * <pre>
 *   # Start (default port 8080)
 *   java -jar langgraph-mcp-server.jar
 *
 *   # Custom port
 *   java -Dserver.port=9090 -jar langgraph-mcp-server.jar
 *
 *   # Register with Claude Desktop / Claude Code (SSE transport)
 *   {
 *     "mcpServers": {
 *       "langgraph": {
 *         "url": "http://localhost:8080/sse"
 *       }
 *     }
 *   }
 * </pre>
 */
public class McpServerApplication {

    private static final Logger log = LoggerFactory.getLogger(McpServerApplication.class);

    private static final int    DEFAULT_PORT      = 8080;
    private static final String SSE_ENDPOINT      = "/sse";
    private static final String MESSAGE_ENDPOINT  = "/message";
    private static final String UI_PATH           = "/ui";

    public static void main(String[] args) throws Exception {
        int port = Integer.getInteger("server.port", DEFAULT_PORT);
        String baseUrl = "http://localhost:" + port;

        log.info("LangGraph MCP Server starting on port {}…", port);

        // ── 1. Create the SSE transport (it IS a Jakarta Servlet) ─────────────
        var sseTransport = HttpServletSseServerTransportProvider.builder()
                .objectMapper(new ObjectMapper().findAndRegisterModules())
                .baseUrl(baseUrl)
                .sseEndpoint(SSE_ENDPOINT)
                .messageEndpoint(MESSAGE_ENDPOINT)
                .build();

        // ── 2. Wire up MCP server (sets session factory on the transport) ─────
        McpSyncServer mcpServer = McpServerConfig.build(sseTransport);
        log.info("MCP server built with SSE transport.");

        // ── 3. Configure embedded Jetty ───────────────────────────────────────
        Server jetty = new Server();
        var connector = new ServerConnector(jetty);
        connector.setPort(port);
        jetty.addConnector(connector);

        var ctx = new ServletContextHandler(ServletContextHandler.NO_SESSIONS);
        ctx.setContextPath("/");

        // /ui  → standalone test console (more specific — registered first)
        ctx.addServlet(new ServletHolder("test-ui", new TestUiServlet()), UI_PATH);

        // /* → MCP SSE transport (handles GET /sse and POST /message internally)
        var sseHolder = new ServletHolder("mcp-sse", sseTransport);
        sseHolder.setAsyncSupported(true);
        ctx.addServlet(sseHolder, "/*");

        jetty.setHandler(ctx);

        // ── 4. Graceful shutdown ──────────────────────────────────────────────
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            log.info("Shutdown signal received — stopping server…");
            try {
                mcpServer.closeGracefully();
                jetty.stop();
            } catch (Exception e) {
                log.warn("Error during shutdown: {}", e.getMessage());
            }
        }));

        // ── 5. Start ──────────────────────────────────────────────────────────
        jetty.start();

        log.info("┌─────────────────────────────────────────────────────┐");
        log.info("│  LangGraph MCP Server  READY                        │");
        log.info("│                                                      │");
        log.info("│  MCP SSE endpoint : {}{}          │", baseUrl, SSE_ENDPOINT);
        log.info("│  MCP messages     : {}{}      │", baseUrl, MESSAGE_ENDPOINT);
        log.info("│  Test console     : {}{}/                │", baseUrl, UI_PATH);
        log.info("└─────────────────────────────────────────────────────┘");

        jetty.join();  // blocks until Jetty exits
        log.info("Server stopped.");
    }
}
