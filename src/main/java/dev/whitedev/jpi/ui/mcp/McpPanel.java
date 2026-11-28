package dev.whitedev.jpi.ui.mcp;

import dev.whitedev.jpi.mcp.JpiMcpRuntime;
import dev.whitedev.jpi.mcp.McpLocalBridge;
import dev.whitedev.jpi.mcp.McpSharedCases;
import dev.whitedev.jpi.ui.Async;
import dev.whitedev.jpi.ui.Ui;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.Timer;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.util.Arrays;
import java.util.List;

public final class McpPanel extends JPanel {
    private final JpiMcpRuntime runtime;
    private final JLabel status = new JLabel();
    private final JButton enable = Ui.primaryButton("Enable local bridge");
    private final JButton disable = Ui.secondaryButton("Disable bridge");
    private final JButton copy = Ui.secondaryButton("Copy token");
    private final JButton share = Ui.secondaryButton("Share saved cases...");
    private final JButton clear = Ui.secondaryButton("Stop sharing cases");
    private boolean starting;
    private boolean loadingCases;
    private long shareRequest;
    private final DefaultTableModel calls = new DefaultTableModel(new String[]{"Time", "Client", "Tool", "PID", "Duration (ms)", "Status", "Results", "Error"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final Timer refresh = new Timer(1000, event -> refresh());
    private Object lastEntries;

    public McpPanel(JpiMcpRuntime runtime) {
        super(new BorderLayout(0, 12));
        this.runtime = runtime;
        setOpaque(false);
        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.setOpaque(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        actions.add(enable);
        actions.add(disable);
        actions.add(copy);
        actions.add(share);
        actions.add(clear);
        enable.addActionListener(event -> startBridge());
        disable.addActionListener(event -> {
            shareRequest++;
            loadingCases = false;
            runtime.disableBridge();
            refresh();
        });
        copy.addActionListener(event -> copyToken());
        share.addActionListener(event -> share());
        clear.addActionListener(event -> {
            shareRequest++;
            loadingCases = false;
            runtime.cases().replace(List.of());
            refresh();
        });
        copy.setToolTipText("Copies the credential for this running bridge. Keep it private.");
        share.setToolTipText("Choose up to two case files whose saved evidence the client may read.");
        top.add(Ui.sectionHeader("AI / MCP", "Connect a read-only diagnostics client to this JPI window.", actions), BorderLayout.NORTH);
        top.add(status, BorderLayout.CENTER);
        var help = Ui.outputArea();
        help.setText("Client command: java -jar /absolute/path/jpi.jar --mcp-bridge PORT\n"
                + "Set JPI_MCP_TOKEN in the client environment. Use the port displayed here.\n"
                + "The bridge uses this window's active JVM and only the cases you share here.\n"
                + "Disabling the bridge disconnects the client and invalidates the token.\n"
                + "No tools attach, execute code, load agents, patch classes, or modify fields.\n"
                + "Audit log: " + runtime.audit().path());
        top.add(help, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        add(Ui.scroll(new JTable(calls)), BorderLayout.CENTER);
        refresh();
    }

    private void refresh() {
        McpLocalBridge bridge = runtime.bridge();
        enable.setEnabled(bridge == null && !starting);
        disable.setEnabled(bridge != null);
        copy.setEnabled(bridge != null);
        share.setEnabled(bridge != null && !loadingCases);
        var shared = runtime.cases().snapshot();
        clear.setEnabled(bridge != null && (loadingCases || !shared.isEmpty()));
        var snapshot = runtime.sessions().snapshot();
        String connection = bridge == null ? "Local bridge off" : "Local port " + bridge.port()
                + (bridge.connected() ? " | Client connected" : " | Waiting for client");
        status.setText(connection + (runtime.running() ? " | Legacy STDIO running" : "")
                + " | Target PID: " + (snapshot.session() == null ? "None" : snapshot.session().target().id())
                + " | Shared cases: " + shared.size());
        var entries = runtime.audit().recent();
        if (entries.equals(lastEntries)) return;
        lastEntries = entries;
        calls.setRowCount(0);
        for (var entry : entries)
            calls.addRow(new Object[]{entry.timestamp(), entry.client(), entry.tool(), entry.targetPid(),
                    entry.durationMillis(), entry.status(), entry.resultCount(), entry.errorCode()});
    }

    private void startBridge() {
        int confirm = JOptionPane.showConfirmDialog(this,
                "Allow a client with this bridge's token to read live thread stacks and collected exceptions\n"
                        + "from whichever JVM is selected in this window? Only share the token with a client you trust.",
                "Enable local MCP bridge", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.OK_OPTION) return;
        starting = true;
        refresh();
        Async.run(runtime::enableBridge, bridge -> {
            starting = false;
            refresh();
        }, error -> {
            starting = false;
            refresh();
            if (isDisplayable()) Ui.error(this, error);
        });
    }

    private void copyToken() {
        var bridge = runtime.bridge();
        if (bridge == null) return;
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(bridge.token()), null);
        } catch (IllegalStateException error) {
            Ui.error(this, error);
        }
    }

    private void share() {
        var bridge = runtime.bridge();
        if (bridge == null) return;
        JFileChooser picker = new JFileChooser();
        picker.setMultiSelectionEnabled(true);
        picker.setFileFilter(new FileNameExtensionFilter("JPI Investigation Case", "jpisession"));
        if (picker.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        var paths = Arrays.stream(picker.getSelectedFiles()).map(File::toPath).toList();
        if (paths.isEmpty() || paths.size() > 2) {
            JOptionPane.showMessageDialog(this, "Select one or two .jpisession files.");
            return;
        }
        int confirm = JOptionPane.showConfirmDialog(this,
                "Share evidence from the selected cases? Saved labels and evidence may contain sensitive data.\n"
                        + "This replaces all previously shared cases.",
                "Share case evidence", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (confirm != JOptionPane.OK_OPTION || bridge != runtime.bridge()) return;
        long request = ++shareRequest;
        loadingCases = true;
        refresh();
        Async.run(() -> McpSharedCases.load(paths), result -> {
            if (request != shareRequest || bridge != runtime.bridge()) return;
            loadingCases = false;
            runtime.cases().replace(result);
            refresh();
        }, error -> {
            if (request != shareRequest || bridge != runtime.bridge()) return;
            loadingCases = false;
            refresh();
            Ui.error(this, error);
        });
    }

    @Override
    public void addNotify() {
        super.addNotify();
        refresh.start();
    }

    @Override
    public void removeNotify() {
        refresh.stop();
        super.removeNotify();
    }
}
