package dev.whitedev.jpi.ui;

import com.formdev.flatlaf.extras.FlatSVGIcon;
import dev.whitedev.jpi.attach.CommandLineTokenizer;
import dev.whitedev.jpi.attach.ImprovedAttachService;
import dev.whitedev.jpi.attach.InspectorSession;
import dev.whitedev.jpi.attach.JvmDescriptor;
import dev.whitedev.jpi.attach.JvmDiscovery;
import dev.whitedev.jpi.attach.ProcessInjector;
import dev.whitedev.jpi.attach.jvmti.NativeAgentArtifact;
import dev.whitedev.jpi.deobfuscation.DeobfuscationWorkspace;
import dev.whitedev.jpi.evidence.EvidenceGraphBuilder;
import dev.whitedev.jpi.investigation.InvestigationTarget;
import dev.whitedev.jpi.loader.ClassLoaderSnapshot;
import dev.whitedev.jpi.mcp.JpiMcpRuntime;
import dev.whitedev.jpi.nativeaccess.WindowsNativeAccess;
import dev.whitedev.jpi.nativeaccess.WindowsNetworkAccess;
import dev.whitedev.jpi.plugin.api.JpiContext;
import dev.whitedev.jpi.plugin.api.ui.JpiTab;
import dev.whitedev.jpi.plugin.api.ui.TabGroup;
import dev.whitedev.jpi.plugin.runtime.PluginManager;
import dev.whitedev.jpi.plugin.runtime.RegisteredExtension;
import dev.whitedev.jpi.protocol.Operation;
import dev.whitedev.jpi.ui.analysis.BytecodeCfgPanel;
import dev.whitedev.jpi.ui.analysis.DifferenceTracingPanel;
import dev.whitedev.jpi.ui.analysis.InvestigationPanel;
import dev.whitedev.jpi.ui.cases.InvestigationCasePanel;
import dev.whitedev.jpi.ui.browser.ClassesPanel;
import dev.whitedev.jpi.ui.callgraph.CallGraphHeatmapPanel;
import dev.whitedev.jpi.ui.commands.CommandContext;
import dev.whitedev.jpi.ui.commands.CommandPaletteDialog;
import dev.whitedev.jpi.ui.commands.CommandRegistry;
import dev.whitedev.jpi.ui.commands.CommandShortcuts;
import dev.whitedev.jpi.ui.commands.WorkspaceCommand;
import dev.whitedev.jpi.ui.connection.TunnelAgentDialog;
import dev.whitedev.jpi.ui.context.AnalysisTarget;
import dev.whitedev.jpi.ui.context.ContextAction;
import dev.whitedev.jpi.ui.context.ContextActions;
import dev.whitedev.jpi.ui.debug.DebuggerPanel;
import dev.whitedev.jpi.ui.exceptions.ExceptionAnalyzerPanel;
import dev.whitedev.jpi.ui.evidence.EvidenceGraphPanel;
import dev.whitedev.jpi.ui.file.FileMonitorPanel;
import dev.whitedev.jpi.ui.fingerprint.TargetFingerprintPanel;
import dev.whitedev.jpi.ui.inspection.ConstantSearchPanel;
import dev.whitedev.jpi.ui.inspection.FieldWritesPanel;
import dev.whitedev.jpi.ui.inspection.FieldsPanel;
import dev.whitedev.jpi.ui.inspection.HeapObjectPanel;
import dev.whitedev.jpi.ui.jvmti.NativeJvmtiPanel;
import dev.whitedev.jpi.ui.loader.ClassLoaderExplorerPanel;
import dev.whitedev.jpi.ui.mcp.McpPanel;
import dev.whitedev.jpi.ui.nativeview.DllPanel;
import dev.whitedev.jpi.ui.nativeview.MemoryPanel;
import dev.whitedev.jpi.ui.nativeview.NativeSymbolsPanel;
import dev.whitedev.jpi.ui.nativeview.NetworkPanel;
import dev.whitedev.jpi.ui.plugins.PluginsPanel;
import dev.whitedev.jpi.ui.profiler.ProfilerPanel;
import dev.whitedev.jpi.ui.provenance.ValueTracePanel;
import dev.whitedev.jpi.ui.search.SearchEverythingPanel;
import dev.whitedev.jpi.ui.system.EnvironmentPanel;
import dev.whitedev.jpi.ui.system.OverviewPanel;
import dev.whitedev.jpi.ui.threads.ThreadAnalyzerPanel;
import dev.whitedev.jpi.ui.timeline.RuntimeTimelinePanel;
import dev.whitedev.jpi.ui.timeline.RuntimeTimelineStore;
import dev.whitedev.jpi.ui.tracing.ApiHooksPanel;
import dev.whitedev.jpi.ui.tracing.AsyncTracerPanel;
import dev.whitedev.jpi.ui.tracing.LiveTracerPanel;
import dev.whitedev.jpi.ui.tracing.XrefsPanel;
import dev.whitedev.jpi.ui.workspace.DeobfuscationWorkspacePanel;
import dev.whitedev.jpi.ui.workspace.ExecutorPanel;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

public final class MainFrame extends JFrame {
    private final JvmDiscovery discovery = new JvmDiscovery();
    private final ImprovedAttachService attachService = new ImprovedAttachService();
    private final JComboBox<JvmDescriptor> targets = new JComboBox<>();
    private final JButton attach = Ui.primaryButton("Attach");
    private final JButton nativeAttach = Ui.secondaryButton("Native attach...");
    private final JButton launchEarly = Ui.secondaryButton("Launch with early agent...");
    private final JButton manualEarly = Ui.secondaryButton("Manual agent...");
    private final JButton tunnelAgent = Ui.secondaryButton("Tunnel agent...");
    private final JButton disconnect = Ui.secondaryButton("Disconnect");
    private final JLabel status = new JLabel("Not attached");
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cards = new JPanel(cardLayout);
    private final Map<String, JButton> navigation = new LinkedHashMap<>();
    private final List<SessionAware> views;
    private final List<SessionAware> pluginViews = new ArrayList<>();
    private final Map<String, JComponent> pluginCards = new LinkedHashMap<>();
    private final JPanel workspacePluginNavigation = new JPanel();
    private final JPanel advancedPluginNavigation = new JPanel();
    private final PluginManager pluginManager;
    private final RuntimeTimelineStore timelineStore = new RuntimeTimelineStore();
    private final EvidenceGraphPanel evidenceGraph = new EvidenceGraphPanel(null);
    private final ExceptionAnalyzerPanel exceptionEvidence;
    private final CallGraphHeatmapPanel callGraphEvidence;
    private final JpiMcpRuntime mcp;
    private final SearchEverythingPanel searchEverything;
    private final CommandRegistry commands = new CommandRegistry();
    private final JLabel commandStatus = new JLabel("Ctrl+P Commands | Ctrl+Shift+F Search");
    private CommandPaletteDialog commandPalette;
    private CommandShortcuts commandShortcuts;
    private Supplier<Object> debuggerConnection = () -> null;
    private String activeView = "Overview";
    private InspectorSession session;

    public MainFrame() {
        this(defaultPluginManager());
    }

    public MainFrame(PluginManager pluginManager) {
        this(pluginManager, new JpiMcpRuntime());
    }

    public MainFrame(PluginManager pluginManager, JpiMcpRuntime mcp) {
        super("Java Process Inspector");
        this.pluginManager = pluginManager;
        this.mcp = mcp;
        setIconImage(new FlatSVGIcon("assets/logo.svg", 64, 64).getImage());
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1024, 700));
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        setSize(Math.min(1280, screen.width - 70), Math.min(820, screen.height - 90));
        setLocationRelativeTo(null);

        DeobfuscationWorkspace mappingWorkspace = new DeobfuscationWorkspace();
        OverviewPanel overview = new OverviewPanel(() -> selectView("Investigation Cases"));
        RuntimeTimelinePanel timeline = new RuntimeTimelinePanel(timelineStore);
        DebuggerPanel debugger = new DebuggerPanel(timelineStore);
        LiveTracerPanel tracer = new LiveTracerPanel(mappingWorkspace, timelineStore);
        XrefsPanel xrefs = new XrefsPanel(mappingWorkspace);
        BytecodeCfgPanel cfg = new BytecodeCfgPanel(mappingWorkspace);
        DifferenceTracingPanel differences = new DifferenceTracingPanel(mappingWorkspace, timelineStore);
        CallGraphHeatmapPanel callGraph = new CallGraphHeatmapPanel(mappingWorkspace);
        callGraphEvidence = callGraph;
        InvestigationPanel investigation = new InvestigationPanel(mappingWorkspace,
                target -> {
                    xrefs.selectTarget(target.classIdentifier(), target.className(), target.methodName(), target.descriptor());
                    selectView("Xrefs");
                }, target -> {
            tracer.selectTarget(target.classIdentifier(), target.className(), target.methodName(), target.descriptor());
            selectView("Live tracer");
        }, target -> {
            cfg.selectTarget(target.classIdentifier(), target.className(), target.methodName(), target.descriptor());
            selectView("Bytecode CFG");
        });
        ApiHooksPanel apiHooks = new ApiHooksPanel(mappingWorkspace, xrefs, () -> selectView("Xrefs"),
                pluginManager.extensions(), timelineStore);
        ClassesPanel classes = new ClassesPanel(mappingWorkspace, tracer, xrefs, cfg, differences,
                () -> selectView("Live tracer"), () -> selectView("Xrefs"), () -> selectView("Bytecode CFG"),
                () -> selectView("Difference tracing"), pluginManager.extensions(), timelineStore);
        FileMonitorPanel fileMonitor = new FileMonitorPanel(timelineStore);
        ProfilerPanel profiler = new ProfilerPanel(timelineStore);
        ExceptionAnalyzerPanel exceptions = new ExceptionAnalyzerPanel((action, selection) ->
                openExceptionAnalysis(action, selection, tracer, cfg, debugger));
        exceptionEvidence = exceptions;
        ThreadAnalyzerPanel threadAnalyzer = new ThreadAnalyzerPanel(timelineStore);
        fileMonitor.setNavigation((target, event) -> {
            switch (target) {
                case CALLER -> {
                    classes.selectClass(event.callerClass());
                    selectView("Loaded classes");
                }
                case XREFS -> {
                    xrefs.selectTarget(event.callerClass(), event.callerClass(), event.callerMethod(), event.callerDescriptor());
                    selectView("Xrefs");
                }
                case CFG -> {
                    cfg.selectTarget(event.callerClass(), event.callerClass(), event.callerMethod(), event.callerDescriptor());
                    selectView("Bytecode CFG");
                }
                case INVESTIGATION -> {
                    investigation.investigate(event.path());
                    selectView("Investigation");
                }
                case TIMELINE -> selectView("Runtime timeline");
            }
        });
        classes.setDebuggerIntegration(debugger, () -> selectView("Debugger"));
        xrefs.setDebuggerIntegration(debugger, () -> selectView("Debugger"));
        cfg.setDebuggerIntegration(debugger, () -> selectView("Debugger"));
        tracer.setDebuggerIntegration(debugger, () -> selectView("Debugger"));
        investigation.setDebuggerIntegration(debugger, () -> selectView("Debugger"));
        investigation.setDataFlowTimeline(timelineStore);
        debugger.setTracerIntegration((owner, method, descriptor) -> {
            tracer.selectTarget(owner, owner, method, descriptor);
            selectView("Live tracer");
        });
        DeobfuscationWorkspacePanel deobfuscation = new DeobfuscationWorkspacePanel(mappingWorkspace);
        TargetFingerprintPanel fingerprint = new TargetFingerprintPanel(
                mappingWorkspace, debugger::fingerprintBreakpoints, deobfuscation::setFingerprintWarning);
        ExecutorPanel executor = new ExecutorPanel(mappingWorkspace);
        FieldWritesPanel fieldWrites = new FieldWritesPanel(mappingWorkspace, timelineStore);
        ValueTracePanel valueTrace = new ValueTracePanel(mappingWorkspace, timelineStore);
        fieldWrites.setTraceValueAction(selected -> {
            valueTrace.selectValue(selected);
            selectView("Trace value");
        });
        FieldsPanel fields = new FieldsPanel(mappingWorkspace, timelineStore, fieldWrites,
                () -> selectView("Field writes"));
        HeapObjectPanel heapObjects = new HeapObjectPanel(mappingWorkspace);
        ClassLoaderExplorerPanel loaders = new ClassLoaderExplorerPanel((id, name) -> {
            classes.selectDefinition(id, name);
            selectView("Loaded classes");
        }, type -> {
            heapObjects.inspectLoaderMemory(type);
            selectView("Heap objects");
        });
        EnvironmentPanel environment = new EnvironmentPanel(timelineStore);
        ConstantSearchPanel constantSearch = new ConstantSearchPanel(mappingWorkspace, value -> {
            investigation.investigate(value);
            selectView("Investigation");
        });
        ContextActions contextActions = new ContextActions(
                () -> session != null, (action, target) -> {
            if (target.kind() != AnalysisTarget.Kind.CONSTANT
                    && (target.identifier().isEmpty() || target.identifier().equals(target.owner()))) {
                resolveContextDefinition(target, resolved -> openContextAction(action, resolved,
                        xrefs, tracer, cfg, debugger, fieldWrites, investigation));
            } else {
                openContextAction(action, target, xrefs, tracer, cfg, debugger, fieldWrites, investigation);
            }
        });
        classes.setContextActions(contextActions);
        debugger.setContextActions(contextActions);
        differences.setContextActions(contextActions);
        exceptions.setContextActions(contextActions);
        xrefs.setContextActions(contextActions);
        tracer.setContextActions(contextActions);
        callGraph.setContextActions(contextActions);
        cfg.setContextActions(contextActions);
        investigation.setContextActions(contextActions);
        fields.setContextActions(contextActions);
        fieldWrites.setContextActions(contextActions);
        deobfuscation.setContextActions(contextActions);
        constantSearch.setContextActions(contextActions);
        WindowsNativeAccess windows = new WindowsNativeAccess();
        NetworkPanel network = new NetworkPanel(new WindowsNetworkAccess(), timelineStore);
        MemoryPanel memory = new MemoryPanel(windows);
        DllPanel dll = new DllPanel(windows);
        NativeSymbolsPanel nativeSymbols = new NativeSymbolsPanel();
        PluginsPanel plugins = new PluginsPanel(pluginManager);
        NativeJvmtiPanel nativeJvmti = new NativeJvmtiPanel(attachService, () -> {
            classes.useNativeBackend();
            selectView("Loaded classes");
        });
        searchEverything = new SearchEverythingPanel(mappingWorkspace, timelineStore, exceptions::snapshotForSearch, hit -> {
            switch (hit.category()) {
                case CLASSES, STRINGS -> {
                    classes.selectDefinition(hit.classId(), hit.className());
                    selectView("Loaded classes");
                }
                case METHODS, FIELDS -> {
                    xrefs.selectTarget(hit.classId(), hit.className(), hit.member(), hit.descriptor());
                    selectView("Xrefs");
                }
                case MAPPINGS, NOTES -> {
                    deobfuscation.selectEntry(hit.value());
                    selectView("Deobfuscation");
                }
                case TIMELINE, NETWORK -> {
                    timeline.selectEvent(hit.value());
                    selectView("Runtime timeline");
                }
                case EXCEPTIONS -> {
                    exceptions.selectType(hit.value());
                    selectView("Exception Analyzer");
                }
            }
        });
        searchEverything.setContextActions(contextActions);
        InvestigationCasePanel cases = new InvestigationCasePanel(mappingWorkspace, timelineStore,
                investigation::caseReport, cfg::caseEvidence);
        AsyncTracerPanel asyncTracer = new AsyncTracerPanel(timelineStore, classes::selectedDefinitionId);
        views = new ArrayList<>(Arrays.asList(overview, timeline, profiler, exceptions, threadAnalyzer, debugger, classes, tracer, callGraph, apiHooks, asyncTracer, fileMonitor, xrefs,
                cfg, differences,
                investigation, deobfuscation, fingerprint,
                constantSearch, executor, fields, fieldWrites, valueTrace, loaders, environment, network, heapObjects, nativeSymbols,
                memory, dll, plugins, nativeJvmti, searchEverything, cases));

        addCard("Overview", overview);
        addCard("Search Everything", searchEverything);
        addCard("Target fingerprint", fingerprint);
        addCard("Runtime timeline", timeline);
        addCard("Evidence Graph", evidenceGraph);
        addCard("Profiler", profiler);
        addCard("Exception Analyzer", exceptions);
        addCard("Thread Analyzer", threadAnalyzer);
        addCard("Debugger", debugger);
        addCard("Loaded classes", classes);
        addCard("ClassLoader Explorer", loaders);
        addCard("Live tracer", tracer);
        addCard("Call graph", callGraph);
        addCard("API hooks", apiHooks);
        addCard("Async tracer", asyncTracer);
        addCard("File Monitor", fileMonitor);
        addCard("Xrefs", xrefs);
        addCard("Bytecode CFG", cfg);
        addCard("Difference tracing", differences);
        addCard("Investigation", investigation);
        addCard("Investigation Cases", cases);
        addCard("Deobfuscation", deobfuscation);
        addCard("Constant search", constantSearch);
        addCard("Code executor", executor);
        addCard("Static fields", fields);
        addCard("Field writes", fieldWrites);
        addCard("Trace value", valueTrace);
        addCard("Heap objects", heapObjects);
        addCard("Native symbols", nativeSymbols);
        addCard("Native JVMTI", nativeJvmti);
        addCard("VM environment", environment);
        addCard("Network activity", network);
        addCard("Memory scanner", memory);
        addCard("DLL loader", dll);
        addCard("Plugins", plugins);
        addCard("AI / MCP", new McpPanel(mcp));

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBorder(new EmptyBorder(14, 16, 16, 16));
        content.add(connectionBar(), BorderLayout.NORTH);
        content.add(cards, BorderLayout.CENTER);
        commandStatus.setForeground(Ui.MUTED);
        content.add(commandStatus, BorderLayout.SOUTH);

        JPanel root = new JPanel(new BorderLayout());
        root.add(sidebar(), BorderLayout.WEST);
        root.add(content, BorderLayout.CENTER);
        setContentPane(root);
        configureCommands(contextActions, tracer, cfg, differences, fieldWrites, debugger, callGraph);
        commandPalette = new CommandPaletteDialog(this, commands);
        commandShortcuts = new CommandShortcuts(this, commands, command -> {
            String reason = commands.execute(command, commandContext());
            commandStatus.setText(reason.isEmpty() ? command.title() : reason);
        });

        attach.addActionListener(e -> connect());
        nativeAttach.addActionListener(e -> connectNative());
        launchEarly.addActionListener(e -> launchWithEarlyAgent());
        manualEarly.addActionListener(e -> prepareManualEarlyAgent());
        tunnelAgent.addActionListener(e -> connectTunnel());
        disconnect.addActionListener(e -> disconnect());
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (cases.confirmClose()) dispose();
            }

            @Override
            public void windowClosed(WindowEvent event) {
                cases.close();
                disconnect();
                debugger.close();
                pluginManager.close();
                mcp.close();
                searchEverything.close();
                if (commandShortcuts != null) commandShortcuts.close();
                if (commandPalette != null) commandPalette.dispose();
            }
        });
        pluginManager.extensions().addListener(() -> SwingUtilities.invokeLater(this::syncPluginTabs));
        pluginManager.addListener(() -> SwingUtilities.invokeLater(this::syncPluginTabs));
        syncPluginTabs();
        setSession(null);
        selectView("Overview");
        refreshTargets();
    }

    private void addCard(String name, JComponent component) {
        cards.add(component, name);
    }

    private void openExceptionAnalysis(String action, ExceptionAnalyzerPanel.Selection selection,
                                       LiveTracerPanel tracer, BytecodeCfgPanel cfg, DebuggerPanel debugger) {
        if ("debug".equals(action)) {
            debugger.prepareExceptionBreakpoint(selection.exceptionType());
            selectView("Debugger");
            return;
        }
        InspectorSession current = session;
        if (current == null) return;
        var location = selection.location();
        Async.run(() -> ClassLoaderSnapshot.parse(current.requestText(
                Operation.CLASSLOADER_SNAPSHOT, "")), snapshot -> {
            if (session != current) return;
            var definitions = snapshot.definitions().stream().filter(definition ->
                    definition.name().equals(location.owner()) && "definition".equals(definition.kind())).toList();
            if (definitions.isEmpty()) {
                Ui.error(this, new IllegalStateException("Observed class is no longer available: " + location.owner()));
                return;
            }
            ClassLoaderSnapshot.Definition target = definitions.getFirst();
            if (definitions.size() > 1) {
                String[] options = definitions.stream().map(definition -> snapshot.loaderLabel(definition.loaderId())
                        + " | " + definition.id()).toArray(String[]::new);
                Object choice = JOptionPane.showInputDialog(this,
                        "JFR locations do not identify a live class definition. Choose the defining loader:",
                        "Select class definition", JOptionPane.QUESTION_MESSAGE, null, options, options[0]);
                if (choice == null) return;
                target = definitions.get(Arrays.asList(options).indexOf(choice.toString()));
            }
            tracer.selectTarget(target.id(), target.name(), location.method(), location.descriptor());
            cfg.selectTarget(target.id(), target.name(), location.method(), location.descriptor());
            debugger.prepareExceptionBreakpoint(selection.exceptionType());
            selectView("cfg".equals(action) ? "Bytecode CFG" : "Live tracer");
        }, error -> Ui.error(this, error));
    }

    private void openContextAction(ContextAction action,
                                   AnalysisTarget target,
                                   XrefsPanel xrefs, LiveTracerPanel tracer, BytecodeCfgPanel cfg,
                                   DebuggerPanel debugger, FieldWritesPanel writes, InvestigationPanel investigation) {
        if (session == null || !action.supports(target)) return;
        switch (action) {
            case STATIC_USAGES, RUNTIME_USAGES -> {
                if (target.kind() == AnalysisTarget.Kind.CONSTANT)
                    xrefs.findStringUsages(target.value());
                else xrefs.selectUsages(target, action == ContextAction.RUNTIME_USAGES);
                selectView("Xrefs");
            }
            case TRACE_METHOD -> {
                tracer.selectTarget(target.identifier(), target.owner(), target.member(), target.descriptor());
                selectView("Live tracer");
            }
            case TRACE_CALLERS, TRACE_CALLEES -> xrefs.prepareRelatedTrace(target,
                    action == ContextAction.TRACE_CALLERS,
                    related -> resolveContextDefinition(related, resolved -> openContextAction(
                            ContextAction.TRACE_METHOD, resolved,
                            xrefs, tracer, cfg, debugger, writes, investigation)));
            case CFG -> {
                cfg.selectTarget(target.identifier(), target.owner(), target.member(), target.descriptor());
                selectView("Bytecode CFG");
            }
            case BREAKPOINT -> {
                debugger.prepareMethodBreakpoint(target.owner(), target.member(), target.descriptor());
                selectView("Debugger");
            }
            case WATCH_WRITES -> {
                writes.selectField(target.owner(), target.member(), target.descriptor());
                selectView("Field writes");
            }
            case INVESTIGATE -> {
                if (target.kind() == AnalysisTarget.Kind.METHOD)
                    investigation.investigateMethod(new InvestigationTarget(
                            target.identifier(), target.owner(), target.member(), target.descriptor(), "", 100, 0));
                else investigation.investigate(target.query());
                selectView("Investigation");
            }
        }
    }

    private void resolveContextDefinition(AnalysisTarget target,
                                          Consumer<AnalysisTarget> ready) {
        if (!target.identifier().isEmpty() && !target.identifier().equals(target.owner())) {
            ready.accept(target);
            return;
        }
        InspectorSession current = session;
        if (current == null) return;
        Async.run(() -> ClassLoaderSnapshot.parse(current.requestText(
                Operation.CLASSLOADER_SNAPSHOT, "")), snapshot -> {
            if (session != current) return;
            var definitions = snapshot.definitions().stream().filter(definition ->
                    definition.name().equals(target.owner()) && "definition".equals(definition.kind())).toList();
            if (definitions.isEmpty()) {
                Ui.error(this, new IllegalStateException("No loaded definition found for " + target.owner()));
                return;
            }
            int index = 0;
            if (definitions.size() > 1) {
                String[] choices = definitions.stream().map(definition -> snapshot.loaderLabel(definition.loaderId())
                        + " | " + definition.id()).toArray(String[]::new);
                Object choice = JOptionPane.showInputDialog(this,
                        "This reference has no defining loader. Select the class definition:",
                        "Select class definition", JOptionPane.QUESTION_MESSAGE, null, choices, choices[0]);
                if (choice == null) return;
                index = Arrays.asList(choices).indexOf(choice.toString());
            }
            ready.accept(new AnalysisTarget(target.kind(), definitions.get(index).id(),
                    target.owner(), target.member(), target.descriptor(), target.value()));
        }, error -> {
            if (session == current) Ui.error(this, error);
        });
    }

    private JComponent sidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setBackground(Ui.SIDEBAR);
        sidebar.setBorder(new EmptyBorder(0, 8, 12, 8));
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));

        JPanel brand = new JPanel(new BorderLayout(12, 0));
        brand.setOpaque(false);
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);
        brand.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        JLabel mark = new JLabel(new FlatSVGIcon("assets/logo.svg", 40, 40));
        mark.setPreferredSize(new Dimension(42, 42));
        JPanel brandText = new JPanel();
        brandText.setOpaque(false);
        brandText.setLayout(new BoxLayout(brandText, BoxLayout.Y_AXIS));
        JLabel name = new JLabel("JPI");
        name.setFont(name.getFont().deriveFont(Font.BOLD, 15f));
        JLabel inspector = new JLabel("Process Inspector");
        inspector.setForeground(Ui.MUTED);
        brandText.add(name);
        brandText.add(inspector);
        brand.add(mark, BorderLayout.WEST);
        brand.add(brandText, BorderLayout.CENTER);
        brand.setBorder(new EmptyBorder(12, 12, 12, 12));
        addGroup(sidebar, "Workspace", SectionIcon.Kind.WORKSPACE);
        addNavigation(sidebar, "Overview");
        addNavigation(sidebar, "Command Palette");
        addNavigation(sidebar, "Search Everything");
        addNavigation(sidebar, "Investigation Cases");
        addNavigation(sidebar, "Target fingerprint");
        addGroup(sidebar, "Runtime", SectionIcon.Kind.RUNTIME);
        addNavigation(sidebar, "Runtime timeline");
        addNavigation(sidebar, "Evidence Graph");
        addNavigation(sidebar, "Profiler");
        addNavigation(sidebar, "Exception Analyzer");
        addNavigation(sidebar, "Thread Analyzer");
        addNavigation(sidebar, "Debugger");
        addNavigation(sidebar, "Live tracer");
        addNavigation(sidebar, "Call graph");
        addNavigation(sidebar, "API hooks");
        addNavigation(sidebar, "Async tracer");
        addNavigation(sidebar, "File Monitor");
        addNavigation(sidebar, "Network activity");
        addGroup(sidebar, "Code analysis", SectionIcon.Kind.CODE);
        addNavigation(sidebar, "Loaded classes");
        addNavigation(sidebar, "ClassLoader Explorer");
        addNavigation(sidebar, "Xrefs");
        addNavigation(sidebar, "Bytecode CFG");
        addNavigation(sidebar, "Difference tracing");
        addNavigation(sidebar, "Investigation");
        addNavigation(sidebar, "Deobfuscation");
        addNavigation(sidebar, "Constant search");
        addNavigation(sidebar, "Code executor");
        addNavigation(sidebar, "Static fields");
        addNavigation(sidebar, "Field writes");
        addNavigation(sidebar, "Trace value");
        addNavigation(sidebar, "VM environment");
        configurePluginNavigation(workspacePluginNavigation);
        sidebar.add(workspacePluginNavigation);
        addGroup(sidebar, "Advanced", SectionIcon.Kind.ADVANCED);
        addNavigation(sidebar, "Heap objects");
        addNavigation(sidebar, "Native symbols");
        addNavigation(sidebar, "Native JVMTI");
        addNavigation(sidebar, "Memory scanner");
        addNavigation(sidebar, "DLL loader");
        addNavigation(sidebar, "Plugins");
        addNavigation(sidebar, "AI / MCP");
        configurePluginNavigation(advancedPluginNavigation);
        sidebar.add(advancedPluginNavigation);
        sidebar.add(Box.createVerticalGlue());
        JPanel footer = new JPanel();
        footer.setOpaque(false);
        footer.setLayout(new BoxLayout(footer, BoxLayout.Y_AXIS));
        footer.setBorder(new EmptyBorder(10, 18, 12, 8));
        footer.setAlignmentX(Component.LEFT_ALIGNMENT);
        footer.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        JPanel authorRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        authorRow.setOpaque(false);
        authorRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel createdBy = new JLabel("Created by: ");
        createdBy.setForeground(Ui.MUTED);
        JLabel author = new JLabel("<html><u>0WhiteDev</u></html>");
        author.setForeground(Ui.TEXT);
        author.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        author.setToolTipText("github.com/0WhiteDev");
        author.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                openAuthorProfile();
            }
        });
        authorRow.add(createdBy);
        authorRow.add(author);
        footer.add(authorRow);
        JScrollPane scroll = new JScrollPane(sidebar, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(Ui.SIDEBAR);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        JPanel rail = new JPanel(new BorderLayout());
        rail.setBackground(Ui.SIDEBAR);
        rail.setPreferredSize(new Dimension(194, 0));
        rail.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Ui.BORDER));
        rail.add(brand, BorderLayout.NORTH);
        rail.add(scroll, BorderLayout.CENTER);
        rail.add(footer, BorderLayout.SOUTH);
        return rail;
    }

    private void addGroup(JPanel sidebar, String name, SectionIcon.Kind icon) {
        JLabel label = new JLabel(name, new SectionIcon(icon), SwingConstants.LEADING);
        label.setIconTextGap(8);
        label.setForeground(Ui.MUTED);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 12f));
        label.setBorder(new EmptyBorder(12, 10, 5, 0));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        sidebar.add(label);
    }

    private void openAuthorProfile() {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                throw new IllegalStateException("Opening links is not supported on this system");
            }
            Desktop.getDesktop().browse(URI.create("https:" + "/" + "/github.com/0WhiteDev"));
        } catch (Exception error) {
            Ui.error(this, error);
        }
    }

    private void addNavigation(JPanel sidebar, final String name) {
        JButton button = Ui.navigationButton(name);
        button.addActionListener(e -> selectView(name));
        navigation.put(name, button);
        sidebar.add(button);
        sidebar.add(Box.createVerticalStrut(1));
    }

    private void configurePluginNavigation(JPanel panel) {
        panel.setOpaque(false);
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
    }

    private void syncPluginTabs() {
        for (Map.Entry<String, JComponent> entry : pluginCards.entrySet()) {
            cards.remove(entry.getValue());
            navigation.remove(entry.getKey());
        }
        for (SessionAware view : pluginViews) view.setSession(null);
        pluginViews.clear();
        pluginCards.clear();
        workspacePluginNavigation.removeAll();
        advancedPluginNavigation.removeAll();
        Set<String> names = new HashSet<>(navigation.keySet());
        for (RegisteredExtension<JpiTab> registered : pluginManager.extensions().tabs()) {
            JpiContext context = pluginManager.context(registered.pluginId()).orElse(null);
            if (context == null) continue;
            JpiTab tab = registered.extension();
            String name = uniqueTabName(tab.title(), registered.pluginId(), names);
            JComponent component;
            try {
                component = tab.createComponent(context);
                if (component == null) throw new IllegalStateException("Plugin tab returned no component");
            } catch (Throwable error) {
                JTextArea failure = Ui.outputArea();
                failure.setText("Plugin tab could not be created.\n\n" + error.getClass().getSimpleName() + ": "
                        + (error.getMessage() == null ? "no details" : error.getMessage()));
                component = Ui.scroll(failure);
            }
            addCard(name, component);
            pluginCards.put(name, component);
            addNavigation(tab.group() == TabGroup.WORKSPACE ? workspacePluginNavigation : advancedPluginNavigation, name);
            if (component instanceof SessionAware aware) {
                pluginViews.add(aware);
                aware.setSession(session);
            }
        }
        workspacePluginNavigation.revalidate();
        advancedPluginNavigation.revalidate();
        cards.revalidate();
        cards.repaint();
        refreshViewCommands();
    }

    private static String uniqueTabName(String requested, String pluginId, Set<String> names) {
        String base = requested == null || requested.isBlank() ? "Plugin" : requested.trim();
        String result = base;
        if (names.contains(result)) result = base + " [" + pluginId + "]";
        int suffix = 2;
        while (!names.add(result)) result = base + " [" + pluginId + " " + suffix++ + "]";
        return result;
    }

    private CommandContext commandContext() {
        AnalysisTarget selected = null;
        for (Component component : cards.getComponents())
            if (component.isVisible() && component instanceof JComponent view) {
                selected = ContextActions.selection(getFocusOwner(), view);
                break;
            }
        return new CommandContext(session, selected, activeView, debuggerConnection.get());
    }

    private void configureCommands(ContextActions contextActions, LiveTracerPanel tracer, BytecodeCfgPanel cfg,
                                   DifferenceTracingPanel differences, FieldWritesPanel writes,
                                   DebuggerPanel debugger, CallGraphHeatmapPanel graph) {
        debuggerConnection = debugger::connectionIdentity;
        addCommand("palette", "Command palette", "commands actions navigate", "Ctrl+P", context -> "",
                context -> commandPalette.open(context));
        addCommand("search", "Search Everything", "global classes methods fields strings mappings notes", "Ctrl+Shift+F", context -> "",
                context -> selectView("Search Everything"));
        addCommand("trace.method", "Trace selected method", "live probe arguments return exception", "Ctrl+T",
                context -> firstReason(selectionReason(context, AnalysisTarget.Kind.METHOD, true), tracer.canStartProbe() ? "" : "A probe is being installed"),
                context -> resolveCommandTarget(context, target -> {
                    selectView("Live tracer");
                    tracer.traceTarget(target.identifier(), target.owner(), target.member(), target.descriptor());
                }));
        addCommand("trace.field", "Trace field writes", "watch PUTFIELD PUTSTATIC changes", "",
                context -> firstReason(selectionReason(context, AnalysisTarget.Kind.FIELD, true), writes.canStartTrace() ? "" : "Field write analysis is busy"),
                context -> resolveCommandTarget(context, target -> {
                    selectView("Field writes");
                    writes.traceField(target.identifier(), target.owner(), target.member(), target.descriptor());
                }));
        addCommand("trace.difference", "Start difference trace (baseline)", "record compare runs branches", "",
                context -> firstReason(selectionReason(context, AnalysisTarget.Kind.METHOD, true), differences.canStartRecording() ? "" : "Difference tracing is busy"),
                context -> resolveCommandTarget(context, target -> {
                    selectView("Difference tracing");
                    differences.recordBaseline(target.identifier(), target.owner(), target.member(), target.descriptor());
                }));
        addCommand("trace.cfg", "Trace CFG blocks", "control flow branches coverage", "",
                context -> firstReason(selectionReason(context, AnalysisTarget.Kind.METHOD, true), cfg.canStartBlockTrace() ? "" : "CFG analysis or tracing is busy"),
                context -> resolveCommandTarget(context, target -> {
                    selectView("Bytecode CFG");
                    cfg.traceTarget(target.identifier(), target.owner(), target.member(), target.descriptor());
                }));
        addCommand("xrefs", "Open selected symbol Xrefs", "references callers callees usages", "Ctrl+Alt+X",
                context -> selectionReason(context, null, true),
                context -> contextActions.execute(ContextAction.STATIC_USAGES, context.target()));
        addCommand("graph", "Open call graph", "heatmap runtime counts callers", "Ctrl+G", context -> "", context -> {
            AnalysisTarget target = context.target();
            graph.filterTarget(target == null ? "" : target.owner() + (target.member().isBlank() ? "" : "." + target.member()));
            selectView("Call graph");
        });
        addCommand("identifier", "Copy qualified JVM identifier", "copy original descriptor symbol", "Ctrl+Shift+C",
                context -> context.target() == null || context.target().qualifiedJvmIdentifier().isBlank() ? "Select a JVM class, method, or field" : "",
                context -> contextActions.execute(ContextAction.COPY_JVM_IDENTIFIER, context.target()));
        addCommand("debug.breakpoint", "Toggle method breakpoint", "debug add remove JDWP", "Ctrl+B",
                context -> firstReason(selectionReason(context, AnalysisTarget.Kind.METHOD, false),
                        debugReason(context, debugger), debugger.canToggleMethodBreakpoint() ? "" : "Breakpoint update is busy"),
                context -> debugger.toggleMethodBreakpoint(context.target()));
        addCommand("debug.into", "Step into", "debug JDWP", "F7",
                context -> firstReason(debugReason(context, debugger), debugger.canStep() ? "" : "Suspend the debugger and select a thread"),
                context -> debugger.stepInto());
        addCommand("debug.over", "Step over", "debug JDWP", "F8",
                context -> firstReason(debugReason(context, debugger), debugger.canStep() ? "" : "Suspend the debugger and select a thread"),
                context -> debugger.stepOver());
        addCommand("debug.out", "Step out", "debug JDWP", "Shift+F8",
                context -> firstReason(debugReason(context, debugger), debugger.canStep() ? "" : "Suspend the debugger and select a thread"),
                context -> debugger.stepOut());
        addCommand("debug.continue", "Continue execution", "resume debug JDWP", "F9",
                context -> firstReason(debugReason(context, debugger), debugger.canContinue() ? "" : "The debugger is not suspended"),
                context -> debugger.continueExecution());
        refreshViewCommands();
    }

    private void refreshViewCommands() {
        commands.removePrefix("view.");
        for (String name : navigation.keySet()) {
            if (name.equals("Command Palette") || name.equals("Search Everything") || name.equals("Call graph"))
                continue;
            addCommand("view." + name, "Open " + name, "view navigate workspace", "", context -> "", context -> selectView(name));
        }
    }

    private void addCommand(String id, String title, String keywords, String shortcut,
                            Function<CommandContext, String> unavailable, Consumer<CommandContext> action) {
        KeyStroke key = shortcut.isBlank() ? null : KeyStroke.getKeyStroke(shortcut.replace("Ctrl", "ctrl")
                .replace("Shift", "shift").replace("Alt", "alt").replace('+', ' '));
        commands.add(new WorkspaceCommand(id, title, keywords, shortcut, key, unavailable, action));
    }

    private String selectionReason(CommandContext context, AnalysisTarget.Kind kind, boolean attached) {
        if (attached && (context.session() == null || context.session() != session))
            return "Attach a JVM and select a target in the current session";
        AnalysisTarget target = context.target();
        if (target == null)
            return kind == null ? "Select a JVM symbol" : "Select a " + kind.name().toLowerCase() + " in the active view";
        if (kind != null && target.kind() != kind)
            return "Select a " + kind.name().toLowerCase() + " in the active view";
        if (target.kind() == AnalysisTarget.Kind.CONSTANT) return "Select a class, method, or field";
        if (target.owner().isBlank() || kind == AnalysisTarget.Kind.METHOD && !target.descriptor().startsWith("("))
            return "The selection has no exact JVM signature";
        return "";
    }

    private static String debugReason(CommandContext context, DebuggerPanel debugger) {
        return context.debuggerIdentity() == null || context.debuggerIdentity() != debugger.connectionIdentity()
                ? "Connect JDWP for the current debugging session" : "";
    }

    private static String firstReason(String... reasons) {
        for (String reason : reasons) if (!reason.isEmpty()) return reason;
        return "";
    }

    private void resolveCommandTarget(CommandContext context, Consumer<AnalysisTarget> action) {
        if (context.session() != session || session == null) return;
        resolveContextDefinition(context.target(), target -> {
            if (context.session() == session) action.accept(target);
        });
    }

    private void selectView(String name) {
        if (name.equals("Command Palette")) {
            if (commandPalette != null) commandPalette.open(commandContext());
            return;
        }
        activeView = name;
        if (name.equals("Search Everything")) SwingUtilities.invokeLater(searchEverything::focusSearch);
        cardLayout.show(cards, name);
        if (name.equals("Evidence Graph")) evidenceGraph.loadIfNeeded();
        for (Map.Entry<String, JButton> entry : navigation.entrySet()) {
            boolean selected = entry.getKey().equals(name);
            entry.getValue().setBackground(selected ? Ui.SURFACE_LIGHT : Ui.SIDEBAR);
            entry.getValue().setForeground(selected ? Color.WHITE : Ui.MUTED);
            entry.getValue().setSelected(selected);
        }
    }

    private JPanel connectionBar() {
        JPanel bar = Ui.card(new BorderLayout(10, 0));
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(Ui.BORDER),
                new EmptyBorder(10, 14, 10, 14)));
        JPanel top = new JPanel(new BorderLayout(16, 0));
        top.setOpaque(false);
        JPanel label = new JPanel();
        label.setOpaque(false);
        label.setLayout(new BoxLayout(label, BoxLayout.Y_AXIS));
        JLabel heading = new JLabel("Target JVM");
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 14f));
        label.add(heading);

        targets.setPreferredSize(new Dimension(360, 36));
        targets.setToolTipText("Select the local Java process to inspect");
        targets.getAccessibleContext().setAccessibleName("Target JVM");
        JButton refresh = Ui.secondaryButton("Refresh");
        refresh.setToolTipText("Scan again for running local JVMs");
        refresh.addActionListener(e -> refreshTargets());
        attach.setToolTipText("Start an inspection session for the selected JVM");
        disconnect.setToolTipText("End the inspection session without stopping the target");

        status.setOpaque(true);
        status.setHorizontalAlignment(SwingConstants.CENTER);
        status.setBorder(new EmptyBorder(7, 12, 7, 12));
        status.putClientProperty("FlatLaf.style", "arc: 999");
        top.add(label, BorderLayout.NORTH);
        top.add(status, BorderLayout.CENTER);

        JPanel selector = new JPanel(new BorderLayout(10, 0));
        selector.setOpaque(false);
        JPanel process = new JPanel(new GridBagLayout());
        process.setOpaque(false);
        GridBagConstraints fill = new GridBagConstraints();
        fill.weightx = 1;
        fill.fill = GridBagConstraints.HORIZONTAL;
        process.add(targets, fill);
        selector.add(process, BorderLayout.CENTER);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(refresh);
        actions.add(attach);
        actions.add(disconnect);
        JButton options = Ui.secondaryButton("More...");
        options.setToolTipText("Show additional connection and launch options");
        options.addActionListener(event -> {
            JPopupMenu menu = new JPopupMenu();
            for (JButton action : List.of(tunnelAgent, manualEarly, launchEarly, nativeAttach)) {
                JMenuItem item = menu.add(action.getText());
                item.setEnabled(action.isEnabled());
                item.addActionListener(selected -> action.doClick());
            }
            menu.show(options, 0, options.getHeight());
        });
        actions.add(options);
        JPanel aligned = new JPanel(new GridBagLayout());
        aligned.setOpaque(false);
        aligned.add(actions);
        selector.add(aligned, BorderLayout.EAST);
        bar.add(top, BorderLayout.WEST);
        bar.add(selector, BorderLayout.CENTER);
        return bar;
    }

    private void refreshTargets() {
        targets.removeAllItems();
        targets.addItem(new JvmDescriptor("", "Discovering JVMs..."));
        Async.run(discovery::discover, found -> {
            targets.removeAllItems();
            for (JvmDescriptor target : found) targets.addItem(target);
            if (found.isEmpty()) targets.addItem(new JvmDescriptor("", "No attachable JVM found"));
        }, error -> Ui.error(this, error));
    }

    private void connect() {
        final JvmDescriptor target = (JvmDescriptor) targets.getSelectedItem();
        if (target == null || target.id().isEmpty()) return;
        attach.setEnabled(false);
        targets.setEnabled(false);
        setStatus("Connecting...", Ui.WARNING, Ui.SURFACE_LIGHT);
        Async.run(() -> attachService.attach(target), connected -> {
            setSession(connected);
            setStatus("Attached  |  PID " + target.id(), Ui.SUCCESS, new Color(22, 62, 52));
        }, error -> {
            setSession(null);
            setStatus("Attach failed", Ui.WARNING, new Color(69, 48, 25));
            Ui.error(this, error);
        });
    }

    private void connectNative() {
        JvmDescriptor selected = (JvmDescriptor) targets.getSelectedItem();
        String pid = JOptionPane.showInputDialog(this, "PID of the local JVM to inspect",
                selected == null ? "" : selected.id());
        if (pid == null || pid.isBlank()) return;
        JvmDescriptor target = new JvmDescriptor(pid.trim(), "Native JVM " + pid.trim());
        attach.setEnabled(false);
        nativeAttach.setEnabled(false);
        targets.setEnabled(false);
        setStatus("Connecting natively...", Ui.WARNING, Ui.SURFACE_LIGHT);
        Async.run(() -> attachService.attachNative(target), connected -> {
            setSession(connected);
            setStatus("Native  |  PID " + target.id(), Ui.SUCCESS, new Color(22, 62, 52));
        }, error -> {
            setSession(null);
            Ui.error(this, error);
        });
    }

    private void launchWithEarlyAgent() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select the executable JAR to launch with JPI before main()");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        final File targetJar = chooser.getSelectedFile();
        JTextField vmArguments = new JTextField();
        JTextField applicationArguments = new JTextField();
        JCheckBox nativeBackend = new JCheckBox("Start bundled native JVMTI backend before main()");
        nativeBackend.setOpaque(false);
        vmArguments.putClientProperty("JTextField.placeholderText", "-Xmx2g -Dexample=value");
        applicationArguments.putClientProperty("JTextField.placeholderText", "--profile analysis");
        JPanel form = new JPanel(new BorderLayout(0, 8));
        JPanel fields = new JPanel(new GridLayout(4, 1, 0, 6));
        fields.add(new JLabel("Optional JVM arguments"));
        fields.add(vmArguments);
        fields.add(new JLabel("Optional application arguments"));
        fields.add(applicationArguments);
        form.add(fields, BorderLayout.CENTER);
        form.add(nativeBackend, BorderLayout.SOUTH);
        if (JOptionPane.showConfirmDialog(this, form, "Launch with early JPI agent",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        final List<String> vmArgs;
        final List<String> appArgs;
        try {
            vmArgs = CommandLineTokenizer.parse(vmArguments.getText());
            appArgs = CommandLineTokenizer.parse(applicationArguments.getText());
        } catch (IllegalArgumentException error) {
            Ui.error(this, error);
            return;
        }
        boolean useNative = nativeBackend.isSelected();
        attach.setEnabled(false);
        launchEarly.setEnabled(false);
        targets.setEnabled(false);
        setStatus("Launching before main()...", Ui.WARNING, Ui.SURFACE_LIGHT);
        Async.run(() -> {
            NativeAgentArtifact artifact = useNative ? NativeAgentArtifact.extractBundled() : null;
            return attachService.launch(targetJar, vmArgs, appArgs, artifact);
        }, result -> {
            setSession(result.session());
            setStatus((useNative ? "Attached early with JVMTI" : "Attached early")
                            + "  |  PID " + result.session().target().id(),
                    Ui.SUCCESS, new Color(60, 60, 60));
            status.setToolTipText("Target output: " + result.logFile().getAbsolutePath());
        }, error -> {
            setSession(null);
            setStatus("Early launch failed", Ui.WARNING, new Color(69, 48, 25));
            Ui.error(this, error);
        });
    }

    private void prepareManualEarlyAgent() {
        final ImprovedAttachService.PreparedAgentSession prepared;
        try {
            prepared = attachService.prepareEarlyAgent();
        } catch (Exception error) {
            Ui.error(this, error);
            return;
        }
        JTextArea argument = new JTextArea(prepared.jvmArgument(), 3, 68);
        argument.setEditable(false);
        argument.setLineWrap(true);
        argument.setWrapStyleWord(false);
        JTextField pid = new JTextField();
        pid.putClientProperty("JTextField.placeholderText", "Optional PID (enables native/network views)");
        JPanel form = new JPanel(new BorderLayout(0, 10));
        form.add(new JLabel("Add this argument to the target JVM startup options, then start the application:"), BorderLayout.NORTH);
        form.add(Ui.scroll(argument), BorderLayout.CENTER);
        form.add(pid, BorderLayout.SOUTH);
        Object[] options = {"Copy and wait", "Cancel"};
        int choice = JOptionPane.showOptionDialog(this, form, "Manual early-agent connection",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        if (choice != 0) {
            prepared.close();
            return;
        }
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                new StringSelection(prepared.jvmArgument()), null);
        attach.setEnabled(false);
        launchEarly.setEnabled(false);
        manualEarly.setEnabled(false);
        targets.setEnabled(false);
        setStatus("Waiting for early agent...", Ui.WARNING, Ui.SURFACE_LIGHT);
        String targetPid = pid.getText();
        Async.run(() -> prepared.await(targetPid, "External JVM"), connected -> {
            setSession(connected);
            setStatus("Attached  |  PID " + connected.target().id(), Ui.SUCCESS, new Color(60, 60, 60));
        }, error -> {
            prepared.close();
            setSession(null);
            setStatus("Early-agent timeout", Ui.WARNING, new Color(69, 48, 25));
            Ui.error(this, error);
        });
    }

    private void connectTunnel() {
        TunnelAgentDialog.ConnectionRequest request = TunnelAgentDialog.showDialog(this, attachService);
        if (request == null) return;
        attach.setEnabled(false);
        launchEarly.setEnabled(false);
        manualEarly.setEnabled(false);
        tunnelAgent.setEnabled(false);
        targets.setEnabled(false);
        setStatus(request.localPreloaded() ? "Connecting to preloaded agent..." : "Connecting through tunnel...", Ui.WARNING, Ui.SURFACE_LIGHT);
        Async.run(() -> request.localPreloaded()
                ? attachService.connectPreloadedAgent(request.localPort(), request.token(), new JvmDescriptor(request.pid(), request.displayName()))
                : attachService.connectTunnel(request.localPort(), request.token(), request.pid(), request.displayName()), connected -> {
            setSession(connected);
            setStatus((request.localPreloaded() ? "Attached through preloaded agent  |  PID " : "Attached through tunnel  |  PID ") + connected.target().id(),
                    Ui.SUCCESS, new Color(60, 60, 60));
        }, error -> {
            setSession(null);
            setStatus("Tunnel connection failed", Ui.WARNING, new Color(69, 48, 25));
            Ui.error(this, error);
        });
    }

    private void disconnect() {
        InspectorSession current = session;
        session = null;
        if (current != null) current.close();
        setSession(null);
    }

    private void setSession(InspectorSession value) {
        session = value;
        mcp.sessions().setSession(value);
        timelineStore.beginSession(value == null ? "" : value.target().id());
        evidenceGraph.setLoader(value == null ? null
                : () -> EvidenceGraphBuilder.live(timelineStore.events(), exceptionEvidence.snapshotForSearch(),
                callGraphEvidence.evidenceSnapshot()));
        pluginManager.setSession(value);
        for (SessionAware view : views) view.setSession(value);
        for (SessionAware view : pluginViews) view.setSession(value);
        boolean connected = value != null;
        attach.setEnabled(!connected);
        nativeAttach.setEnabled(!connected && ProcessInjector.isSupported());
        launchEarly.setEnabled(!connected);
        manualEarly.setEnabled(!connected);
        tunnelAgent.setEnabled(!connected);
        disconnect.setEnabled(connected);
        targets.setEnabled(!connected);
        if (!connected) setStatus("Not attached", Ui.MUTED, Ui.SURFACE_LIGHT);
    }

    private static PluginManager defaultPluginManager() {
        PluginManager manager = new PluginManager();
        try {
            manager.reload();
        } catch (Exception ignored) {
        }
        return manager;
    }

    private void setStatus(String text, Color foreground, Color background) {
        status.setText(text);
        status.setForeground(foreground);
        status.setBackground(background);
    }
}
