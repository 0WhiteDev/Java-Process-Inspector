package dev.whitedev.jpi.ui.tracing;

import dev.whitedev.jpi.analysis.async.AsyncExecutionEvent;
import dev.whitedev.jpi.analysis.async.AsyncExecutionEvent.Batch;
import dev.whitedev.jpi.attach.InspectorSession;
import dev.whitedev.jpi.protocol.Operation;
import dev.whitedev.jpi.ui.Async;
import dev.whitedev.jpi.ui.SessionAware;
import dev.whitedev.jpi.ui.Ui;
import dev.whitedev.jpi.ui.timeline.RuntimeTimelineStore;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.Timer;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

public final class AsyncTracerPanel extends JPanel implements SessionAware {
    private final RuntimeTimelineStore timeline;
    private final JTextField definitions = new JTextField(22);
    private final JSpinner duration = new JSpinner(new SpinnerNumberModel(30, 1, 120, 1));
    private final JButton start = Ui.primaryButton("Start async trace");
    private final JButton stop = Ui.secondaryButton("Stop");
    private final JLabel status = new JLabel("Select exact loaded class definitions that submit tasks.");
    private final Timer timer = new Timer(750, event -> fetch(Operation.ASYNC_TRACE_EVENTS));
    private final Map<Long, Task> tasks = new LinkedHashMap<>();
    private final DefaultTableModel rows = new DefaultTableModel(new Object[]{
            "Task", "Submitted by", "Executed on", "Submitted", "Started", "Completed", "Parent call", "Observed calls", "Submission site"
    }, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private InspectorSession session;
    private boolean running;
    private boolean cleanupNeeded;
    private boolean busy;

    public AsyncTracerPanel(RuntimeTimelineStore timeline, Supplier<String> selectedDefinition) {
        super(new BorderLayout(0, 10));
        this.timeline = timeline;
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 2));
        definitions.putClientProperty("JTextField.placeholderText", "c:1234,c:5678");
        definitions.setToolTipText("Enter up to eight exact definition IDs, separated by commas");
        actions.add(new JLabel("Definition IDs"));
        actions.add(definitions);
        JButton useSelection = Ui.secondaryButton("Use selected class");
        useSelection.addActionListener(event -> {
            String id = selectedDefinition.get();
            if (id.startsWith("c:")) definitions.setText(id);
            else status.setText("Select a loaded class in Loaded classes first.");
        });
        actions.add(useSelection);
        actions.add(new JLabel("Seconds"));
        actions.add(duration);
        actions.add(start);
        actions.add(stop);
        add(Ui.sectionHeader("Async Execution Tracer", "Observe task handoffs between submitting and executing threads.",
                actions), BorderLayout.NORTH);
        JTable table = new JTable(rows);
        table.setAutoCreateRowSorter(true);
        table.setFillsViewportHeight(true);
        add(Ui.scroll(table), BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        start.addActionListener(event -> startTrace());
        stop.addActionListener(event -> fetch(Operation.ASYNC_TRACE_STOP));
        controls();
    }

    @Override
    public void setSession(InspectorSession value) {
        timer.stop();
        session = value;
        running = false;
        cleanupNeeded = false;
        busy = false;
        definitions.setText("");
        tasks.clear();
        rows.setRowCount(0);
        status.setText(value == null ? "Attach to a JVM to start tracing." : "Select definitions that submit tasks.");
        controls();
    }

    private void startTrace() {
        InspectorSession current = session;
        if (current == null || busy || running || cleanupNeeded) return;
        String scope = definitions.getText().strip();
        if (!scope.matches("c:[0-9a-f]{1,8}(\\s*,\\s*c:[0-9a-f]{1,8}){0,7}")) {
            status.setText("Enter one to eight exact class IDs in the form c:1234.");
            return;
        }
        int answer = JOptionPane.showConfirmDialog(this,
                "Instrument supported submission sites in these definitions? Task wrappers change the identity "
                        + "of executor callbacks. Use this in a controlled diagnostic session.",
                "Start Async Execution Tracer", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.OK_OPTION || current != session) return;
        String payload = duration.getValue() + "\n" + scope.replaceAll("\\s*,\\s*", "\n");
        busy = true;
        controls();
        Async.run(() -> current.requestText(Operation.ASYNC_TRACE_START, payload), sites -> {
            if (session != current) return;
            tasks.clear();
            rows.setRowCount(0);
            running = true;
            busy = false;
            status.setText("Recording " + sites + " call sites. Run the application action now.");
            timer.start();
            controls();
        }, error -> {
            if (session != current) return;
            busy = false;
            cleanupNeeded = true;
            status.setText("Could not start: " + error.getMessage());
            controls();
        });
    }

    private void fetch(Operation operation) {
        InspectorSession current = session;
        if (current == null || busy) return;
        busy = true;
        controls();
        Async.run(() -> Batch.parse(current.requestText(operation, "")), batch -> {
            if (session != current) return;
            busy = false;
            for (AsyncExecutionEvent event : batch.events()) {
                tasks.computeIfAbsent(event.taskId(), id -> new Task(event)).update(event);
                timeline.publish(event.timeline());
            }
            if (!batch.events().isEmpty()) {
                rows.setRowCount(0);
                for (Task task : tasks.values()) rows.addRow(task.row());
            }
            running = batch.active();
            cleanupNeeded = !batch.warning().isEmpty();
            if (!running) timer.stop();
            status.setText((running ? "Recording" : "Recording stopped") + " | Submitted: " + batch.submitted()
                    + " | Dropped: " + batch.dropped() + (cleanupNeeded ? " | " + batch.warning() : ""));
            controls();
        }, error -> {
            if (session != current) return;
            busy = false;
            timer.stop();
            status.setText("Could not read async events: " + error.getMessage() + ". Use Stop to retry.");
            cleanupNeeded = true;
            controls();
        });
    }

    private void controls() {
        start.setEnabled(session != null && !busy && !running && !cleanupNeeded);
        stop.setEnabled(session != null && !busy && (running || cleanupNeeded));
        definitions.setEnabled(start.isEnabled());
        duration.setEnabled(start.isEnabled());
    }

    private static final class Task {
        final AsyncExecutionEvent first;
        long start;
        long end;
        long worker;
        long submit;
        int calls;

        Task(AsyncExecutionEvent event) {
            first = event;
        }

        void update(AsyncExecutionEvent event) {
            switch (event.phase()) {
                case SUBMIT -> submit = event.timestamp();
                case START -> {
                    start = event.timestamp();
                    worker = event.threadId();
                }
                case END -> end = event.timestamp();
                case CALL -> calls++;
            }
        }

        Object[] row() {
            return new Object[]{first.taskId(), first.submittingThreadId(), worker == 0 ? "" : worker,
                    time(submit), time(start), time(end), first.parentCallId() == 0 ? "" : first.parentCallId(),
                    calls, first.site()};
        }

        private static String time(long millis) {
            return millis == 0 ? "" : Instant.ofEpochMilli(millis).toString();
        }
    }
}
