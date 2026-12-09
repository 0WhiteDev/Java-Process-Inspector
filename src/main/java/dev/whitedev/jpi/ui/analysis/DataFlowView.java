package dev.whitedev.jpi.ui.analysis;

import dev.whitedev.jpi.analysis.dataflow.DefUseGraph;
import dev.whitedev.jpi.analysis.dataflow.FlowObservations;
import dev.whitedev.jpi.analysis.dataflow.FlowResult;
import dev.whitedev.jpi.attach.InspectorSession;
import dev.whitedev.jpi.protocol.Operation;
import dev.whitedev.jpi.ui.Async;
import dev.whitedev.jpi.ui.Ui;
import dev.whitedev.jpi.ui.timeline.RuntimeTimelineStore;

import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JComboBox;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JOptionPane;
import javax.swing.JSplitPane;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class DataFlowView extends JPanel {
    private final DefUseGraph graph;
    private final JList<DefUseGraph.Site> instructions;
    private final DefaultListModel<RelatedSite> related = new DefaultListModel<>();
    private final JComboBox<Mode> mode = new JComboBox<>(Mode.values());
    private final JComboBox<Object> operand = new JComboBox<>();
    private final JLabel status = new JLabel();
    private long selection;

    public static void openLive(Component parent, InspectorSession session, String id, String owner, String method,
                                String descriptor, RuntimeTimelineStore timeline, BooleanSupplier current) {
        Async.run(() -> FlowResult.live(session.request(Operation.CLASS_BYTES, id), id, method, descriptor,
                timeline == null ? List.of() : timeline.events()), result -> {
            if (!current.getAsBoolean()) return;
            var view = new DataFlowView(result.graph(), owner + "." + method + descriptor + " | " + id, result.observations());
            JOptionPane.showMessageDialog(parent, view, "Bytecode Data Flow", JOptionPane.PLAIN_MESSAGE);
        }, error -> {
            if (current.getAsBoolean()) Ui.error(parent, error);
        });
    }

    public DataFlowView(DefUseGraph graph, String method) {
        this(graph, method, FlowObservations.NONE);
    }

    public DataFlowView(DefUseGraph graph, String method, FlowObservations observations) {
        super(new BorderLayout(0, 8));
        this.graph = graph;
        JLabel heading = new JLabel(method);
        heading.putClientProperty("html.disable", true);
        heading.setToolTipText("Exact method and class definition");
        JPanel header = new JPanel(new BorderLayout(8, 0));
        header.add(heading, BorderLayout.CENTER);
        JButton evidence = Ui.secondaryButton("Observations and limits");
        evidence.addActionListener(event -> {
            var output = Ui.outputArea();
            output.setText(observations.summary() + "\n" + String.join(", ", observations.callIds())
                    + "\n\nStatic boundaries\n" + String.join("\n", graph.details().boundaries()));
            output.setRows(12);
            output.setColumns(72);
            output.setCaretPosition(0);
            JOptionPane.showMessageDialog(this, Ui.scroll(output), "Data Flow evidence", JOptionPane.PLAIN_MESSAGE);
        });
        header.add(evidence, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        instructions = new JList<>(graph.sites().toArray(DefUseGraph.Site[]::new));
        prepare(instructions);
        JList<RelatedSite> dependencies = new JList<>(related);
        prepare(dependencies);
        dependencies.setToolTipText("Double-click or press Enter to inspect this site");
        Runnable follow = () -> {
            RelatedSite selected = dependencies.getSelectedValue();
            if (selected == null) return;
            instructions.setSelectedIndex(selected.index());
            instructions.ensureIndexIsVisible(selected.index());
        };
        dependencies.registerKeyboardAction(event -> follow.run(), KeyStroke.getKeyStroke("ENTER"), WHEN_FOCUSED);
        dependencies.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2) follow.run();
            }
        });
        JPanel results = new JPanel(new BorderLayout(0, 6));
        JPanel controls = new JPanel(new GridLayout(1, 2, 6, 0));
        controls.add(mode);
        controls.add(operand);
        operand.setToolTipText("Narrow origin or backward search to a receiver or argument at this call");
        results.add(controls, BorderLayout.NORTH);
        results.add(Ui.scroll(dependencies), BorderLayout.CENTER);
        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, Ui.scroll(instructions), results);
        split.setResizeWeight(.5);
        split.setDividerLocation(360);
        add(split, BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);
        setPreferredSize(new Dimension(790, 440));
        instructions.addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                operand.removeAllItems();
                operand.addItem("Whole instruction");
                for (DefUseGraph.CallInput input : graph.callInputs().getOrDefault(instructions.getSelectedIndex(), List.of()))
                    operand.addItem(input);
                refresh();
            }
        });
        mode.addActionListener(event -> refresh());
        operand.addActionListener(event -> refresh());
        if (!graph.sites().isEmpty()) instructions.setSelectedIndex(0);
    }

    private static void prepare(JList<?> list) {
        DefaultListCellRenderer renderer = new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> source, Object value, int index, boolean selected,
                                                          boolean focused) {
                Object label = value instanceof DefUseGraph.Site ? "v" + index + "  " + value : value;
                return super.getListCellRendererComponent(source, label, index, selected, focused);
            }
        };
        renderer.putClientProperty("html.disable", true);
        list.setCellRenderer(renderer);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    }

    private void refresh() {
        related.clear();
        long request = ++selection;
        int selected = instructions.getSelectedIndex();
        if (selected < 0) return;
        Mode selectedMode = (Mode) mode.getSelectedItem();
        operand.setEnabled(operand.getItemCount() > 1 && (selectedMode == Mode.ORIGINS || selectedMode == Mode.BACKWARD));
        DefUseGraph.CallInput input = operand.getSelectedItem() instanceof DefUseGraph.CallInput item ? item : null;
        if (selectedMode == Mode.BACKWARD || selectedMode == Mode.FORWARD) {
            status.setText("Finding possible dependencies...");
            Async.run(() -> selectedMode == Mode.FORWARD ? graph.forward(selected)
                    : input == null ? graph.backward(selected) : graph.backward(input), links -> {
                if (request == selection) showLinks(links);
            }, error -> {
                if (request == selection) status.setText("Could not build the slice: " + error.getMessage());
            });
            return;
        }
        showLinks(switch (selectedMode) {
            case ORIGINS -> input == null ? graph.inputs().get(selected) : input.origins();
            case CONSUMERS -> graph.users().get(selected);
            case CONTROL -> graph.conditions().get(selected);
            case EXCEPTIONS -> graph.details().exceptional().get(selected);
            case MEMORY -> graph.details().memory().get(selected);
            default -> throw new IllegalStateException("Expected a direct dependency view");
        });
    }

    private void showLinks(List<Integer> links) {
        for (int index : links) related.addElement(new RelatedSite(index, graph.sites().get(index)));
        status.setText((graph.partial() ? "Partial static analysis" : "Possible static dependencies")
                + " | " + links.size() + " related sites | Not runtime evidence");
    }

    private enum Mode {
        ORIGINS("Value origins / direct inputs"),
        CONSUMERS("Direct value consumers"),
        BACKWARD("Backward data slice"),
        FORWARD("Forward data slice"),
        CONTROL("Controlling branches (normal flow)"),
        EXCEPTIONS("Possible exception transfers"),
        MEMORY("Possible prior memory writes");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private record RelatedSite(int index, DefUseGraph.Site site) {
        @Override
        public String toString() {
            return "v" + index + "  " + site;
        }
    }
}
