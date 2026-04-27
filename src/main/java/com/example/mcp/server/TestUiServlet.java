package com.example.mcp.server;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Serves the standalone MCP test UI at {@code GET /ui}.
 *
 * <p>The page is read from {@code /static/test-ui.html} on the classpath so it
 * can be embedded in the fat JAR without any additional resource handling.
 */
public class TestUiServlet extends HttpServlet {

    private static final Logger log = LoggerFactory.getLogger(TestUiServlet.class);
    private static final String RESOURCE = "/static/test-ui.html";

    private String cachedHtml;

    @Override
    public void init() {
        try (InputStream in = TestUiServlet.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                log.error("Test UI resource not found on classpath: {}", RESOURCE);
                cachedHtml = "<h1>Test UI resource not found: " + RESOURCE + "</h1>";
            } else {
                cachedHtml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                log.info("Test UI loaded from classpath ({})", RESOURCE);
            }
        } catch (IOException e) {
            log.error("Failed to load test UI", e);
            cachedHtml = "<h1>Error loading test UI: " + e.getMessage() + "</h1>";
        }
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        resp.setContentType("text/html; charset=UTF-8");
        resp.setCharacterEncoding("UTF-8");
        resp.setHeader("Cache-Control", "no-cache");
        resp.getWriter().write(cachedHtml);
    }
}
