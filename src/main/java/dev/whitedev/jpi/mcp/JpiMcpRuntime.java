package dev.whitedev.jpi.mcp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.List;

public final class JpiMcpRuntime implements AutoCloseable {
    private final McpSessionState sessions = new McpSessionState();
    private final McpAuditLog audit;
    private volatile JpiMcpServer server;
    private final McpSharedCases cases = new McpSharedCases();
    private volatile McpLocalBridge bridge;
    private boolean closed;

    public JpiMcpRuntime() {
        this(Path.of(System.getProperty("user.home"), ".jpi", "mcp"));
    }

    public JpiMcpRuntime(Path auditDirectory) {
        audit = new McpAuditLog(auditDirectory);
    }

    public McpSessionState sessions() {
        return sessions;
    }

    public McpAuditLog audit() {
        return audit;
    }

    public boolean running() {
        return server != null && server.running();
    }

    public McpSharedCases cases() {
        return cases;
    }

    public McpLocalBridge bridge() {
        return bridge;
    }

    public synchronized McpLocalBridge enableBridge() throws IOException {
        if (closed) throw new IOException("JPI is closing.");
        if (bridge == null) bridge = new McpLocalBridge(sessions, audit, cases);
        return bridge;
    }

    public synchronized void disableBridge() {
        if (bridge != null) bridge.close();
        bridge = null;
        cases.replace(List.of());
    }

    public void serve(InputStream input, OutputStream output) {
        synchronized (this) {
            if (closed) return;
            if (server != null) throw new IllegalStateException("MCP transport is already configured");
            server = new JpiMcpServer(input, output, sessions, audit);
        }
        server.run();
    }

    @Override
    public synchronized void close() {
        closed = true;
        disableBridge();
        JpiMcpServer current = server;
        if (current != null) current.close();
    }
}
