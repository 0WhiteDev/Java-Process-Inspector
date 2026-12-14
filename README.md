<p align="center">
  <img src="docs/logo.svg" width="128" height="128" alt="Java Process Inspector logo">
</p>

<h1 align="center">Java Process Inspector</h1>

<p align="center">
  <strong>Attach, inspect, diagnose, and experiment with a running JVM from one desktop application.</strong><br>
  JPI v2 replaces the DLL-based proof of concept with a JVM agent, an authenticated local session, and a unified GUI.
</p>

<p align="center">
  <a href="#quick-start">Quick Start</a> &bull;
  <a href="#features">Features</a> &bull;
  <a href="#desktop-application">GUI</a> &bull;
  <a href="#architecture">Architecture</a> &bull;
  <a href="#development">Development</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21%2B-grey.svg" alt="Java 21+">
  <img src="https://img.shields.io/badge/platform-JVM%20%7C%20Windows%20native%20tools-lightgrey.svg" alt="Platform">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-lightgrey.svg" alt="MIT License"></a>
  <a href="https://github.com/0WhiteDev/Java-Process-Inspector/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/0WhiteDev/Java-Process-Inspector/ci.yml?branch=main&label=CI" alt="CI status"></a>
  <a href="https://github.com/0WhiteDev/Java-Process-Inspector/releases/latest"><img src="https://img.shields.io/github/v/release/0WhiteDev/Java-Process-Inspector?label=release" alt="Latest release"></a>
</p>

---

## What is JPI?

Java Process Inspector is a desktop diagnostics workspace for a JVM that is already running. Select a local Java process, attach the embedded JPI agent, and inspect it without copying an injector EXE, injector DLL, JNI helper DLLs, or a second application JAR next to the target.

The controller stays outside the inspected JVM. A small agent uses the Java Instrumentation API and communicates only through an authenticated loopback connection. Closing the session removes the control channel, it does not terminate the target.

> Use JPI only with software and processes you are authorized to inspect. Code execution, memory writes, and DLL injection can change or crash the target.

## Quick Start

### Search Everything

Press **Ctrl+Shift+F** or open **Search Everything** in the sidebar to search classes, methods, fields, literal strings, mappings, timeline events, workspace notes, recorded network events, and existing exceptions from one view. The incremental index reuses unchanged symbols across queries and preserves exact class definition IDs. Searches run in the background with per-category limits and report partial coverage. See the [Search Everything guide](docs/search-everything.md) for navigation and index limits.

### Command palette and keyboard workflow

Press **Ctrl+P** to find commands and navigate views without using the sidebar. Contextual actions use the symbol selected in the active view, show why an action is unavailable, and recheck the session before executing. Shortcuts include **Ctrl+T** for method tracing, **Ctrl+B** for method breakpoints, **Ctrl+G** for Call graph, **Ctrl+Alt+X** for Xrefs, and **F7 / F8 / Shift+F8 / F9** for debugger control. Symbol menus and **Ctrl+Shift+C** copy original qualified JVM identifiers. See the [keyboard workflow guide](docs/keyboard-workflow.md) for requirements and trace behavior.

### AI clients through MCP

In an open JPI window, go to **AI / MCP** and enable the local bridge. Configure your client to run `java -jar /absolute/path/jpi.jar --mcp-bridge PORT` with the instance token in `JPI_MCP_TOKEN`. The bridge opens no second window and reads diagnostics from the JVM you selected. You can also explicitly share up to two Investigation Cases for evidence review and comparison. The separate legacy `--mcp` mode remains available. See the [MCP setup and tool reference](docs/mcp.md).

### Requirements

| Component | Required | Notes                                                                            |
|---|---:|----------------------------------------------------------------------------------|
| Controller JDK | Yes | Run the JPI desktop application with Java 21 or newer. |
| Target JVM | Yes | The embedded agent uses Java 8 bytecode and supports Java 8 or newer targets. |
| Maven | Build only | Maven 3.8+ is recommended.                                                       |
| Windows | Native tools only | JVM attach and inspection features are platform-independent.                     |
| Same user | Usually | The OS and target JVM must allow local attach.                                   |

### Build and run

```powershell
git clone https://github.com/0WhiteDev/Java-Process-Inspector.git
cd Java-Process-Inspector
mvn verify
java -jar target/jpi.jar
```

`mvn verify` runs unit tests and a real end-to-end attach test against a temporary child JVM.

Native sources are in [`src/native`](src/native). See the [native README](src/native/README.md) for the layout, build steps and Linux recovery tests.

### Attach to a JVM

For a running JVM with Attach disabled, use **Native attach...** and enter its PID.
This explicit Windows/Linux x86_64 path requires the bundled native build and OS
permission to instrument the process.

1. Start JPI from `target/jpi.jar`.
2. Select an attachable JVM in the top bar and click **Attach**.
3. Pick a tool from the sidebar. Its groups scroll independently of the logo and footer. Use **Ctrl+P** to jump to a tool or **Ctrl+Shift+F** to search the workspace.
4. Click **Disconnect** before closing the target when possible.

No files need to be copied to the target directory. The same `jpi.jar` is both the desktop controller and the Java agent.

The target bar keeps the common connection actions visible. Additional connection modes are under **More...**. To review a saved session without connecting, choose **Open Investigation Cases** on the Overview screen.

The shaded JAR intentionally contains two bytecode levels. Desktop and GUI classes use Java 21, while the `dev.whitedev.jpi.agent` package tree and `dev.whitedev.jpi.protocol` are rebuilt as Java 8 bytecode before packaging. This allows the Java 21 desktop application to attach to targets such as older app installations running Java 8 or Java 17.

### Applications that disable late attach

When you control application startup, use **Launch with early agent...** and select its executable JAR. JPI starts it with `-javaagent:jpi.jar`, installs class tracking before `main()`, and opens the authenticated session automatically. This supported mode works when a JVM intentionally disables late Attach API. Select **Start bundled native JVMTI backend before main()** to load and bind the optional native class-inspection backend at startup, including when dynamic agent loading is disabled. After connecting, open **Native JVMTI** and refresh capabilities before browsing with that backend.

For IDEs, Gradle, application servers, native launchers, or non-executable class paths, use **Manual agent...**. JPI generates a one-use authenticated `-javaagent` argument, copies it to the clipboard, and waits up to two minutes for the target to start. Supplying the optional PID also enables the native memory and network views.

### Inspect through an SSH tunnel

Use **Tunnel agent...** when the target JVM runs on another machine, inside a VM, or behind a network boundary. The dialog generates a one-use token and setup commands for an early agent, remote late attach, and SSH forwarding. The agent listens only on the target machine's loopback interface, while the desktop client connects only to a locally forwarded loopback port.

For late attach, copy `jpi.jar` to the target machine and run the generated command there:

```text
java -jar jpi.jar agent-server --pid 1234 --port 43123 --token <generated-token> --timeout 900
```

Create the forwarding tunnel from the desktop machine:

```text
ssh -N -L 43123:127.0.0.1:43123 user@remote-host
```

Keep the SSH command running, return to **Tunnel agent...**, and click **Connect** with the same local port and token. The late-attach command exits after loading the listener into the target JVM. If the application must be observed before `main()`, use the generated `-javaagent` argument instead of the `agent-server` command. The remote JAR should come from the same JPI build as the desktop application so both sides use the same protocol.

Keep the complete early-agent argument quoted. Bash, PowerShell, and container startup shells treat unquoted semicolons as command separators:

```text
java "-javaagent:jpi.jar=mode=listen;host=127.0.0.1;port=43123;token=<generated-token>;acceptTimeoutSeconds=900" -jar server.jar
```

In Pterodactyl, place this quoted argument before the existing JVM options and `-jar server.jar`. If the panel provides a separate JVM arguments field, paste the complete quoted value into that field.

Pterodactyl usually runs Java in a separate container network namespace. The panel host's loopback address is therefore not the container's loopback address. If the container can reach an authorized SSH endpoint on the desktop, create reverse forwarding from inside the container:

```text
ssh -N -R 43123:127.0.0.1:43123 user@desktop-host
```

For a private relay, create the reverse tunnel from the container to the relay, then create the normal local tunnel from the desktop to the same relay. Keep both SSH sessions running and do not expose the agent port as a public server allocation.

### Agent JAR loaded but agent failed to initialize

This message commonly appears when a Java 21 agent is loaded into a target running Java 8 or Java 17. JPI now rebuilds its embedded agent and protocol as Java 8 bytecode while keeping the desktop application on Java 21.

---

## Desktop application

| Tab | Purpose |
|---|---|
| Overview | Live heap, non-heap, class, thread, GC, uptime, and full thread-dump data |
| Runtime timeline | Unified trace, API hook, profiler, thread lifecycle, network, class-load, field-write, snapshot, and action-marker events correlated by call ID, parent call, thread, and time |
| [Async tracer](docs/async-tracer.md) | Observe task handoffs with explicit task IDs and follow them across threads in Timeline and Evidence Graph |
| Profiler | Timed JFR recordings with CPU and allocation flame graphs plus locks, exceptions, GC, threads, and I/O analysis |
| Exception Analyzer | Live JFR exception dashboard with rolling counts, session totals, first/last seen, distinct threads, observed locations, and tracer/CFG/debugger navigation |
| Thread Analyzer | Live deadlock detection, lock ownership graph, CPU hot threads, contention metrics, parking, thread state history, and creation timeline |
| Debugger | JDWP launch or remote attach, method/source/BCI/exception breakpoints, pause, continue, Resume All, stepping, call stacks, grouped lazy variables, value editing, evaluation, decompiled source, and force return |
| Classes | Paged live definitions, original editable or mapped read-only decompilation, full-source HotSwap, modern method patches, raw bytecode editing, rollback, dumps, and selectable CFR, Vineflower, or Procyon engines |
| Class / Patch diff | Original, Current, and Modified source and bytecode comparisons, compilation previews, session-wide patch history, and fingerprint-checked rollback of individual patches |
| Live tracer | Bounded runtime probes with arguments, results, exceptions, duration, threads, object identity, caller stacks, Time Tunnel, and an interactive call tree |
| Call graph | Live heatmap of observed callers and callees with exact probe counts, total and average time, exceptions, unique callers, and weighted edges |
| API hooks | Ready-to-use Network, Crypto, Files, Reflection, and Class loading profiles that identify exact application call sites |
| File Monitor | Live Java file operations with caller attribution, local allow/block/redirect rules, bounded previews, and Timeline correlation |
| Xrefs | Static and observed Called by and Calls edges, field and type references, constants, and method-level string or endpoint users |
| Bytecode CFG | Interactive basic-block graph with branches, exception edges, dominators, complexity, dead code, and live execution counts |
| [Bytecode Data Flow](docs/data-flow.md) | Static operand origins, consumers, backward and forward slices, and controlling branches, including offline cases |
| Difference tracing | Two-run behavioral comparison with common and unique methods, ordered branch transitions, changed returns, API-call differences, and the first observed divergence |
| Investigation | Deterministic automatic assistant with staged progress, bounded call graph expansion, likely chains, crypto/network evidence, suggested probes, Markdown export, and selected-method CFG |
| Deobfuscation | Persistent aliases, notes, tags, colors, scoped AutoMap, package exclusions, mapping exports, and Code Executor name resolution |
| Constant search | Global search through strings, descriptors, class names, methods, and fields in available class constant pools |
| Executor | Java editor with syntax highlighting, line numbers, folding, bracket matching, and Ctrl+Enter execution |
| Fields | Inspect existing static fields without constructing arbitrary target classes |
| Field writes | Find every bytecode write to a field and capture the exact runtime value transition, writer, thread, source line, call ID, object, and caller stack |
| Trace value | Runtime value provenance from bounded field-write and tracer histories, call-ID and thread correlation, and static value Xrefs |
| Heap objects | Live bounded static-root traversal and offline HPROF analysis with incoming/outgoing references, GC-root paths, retained sizes, and largest retained objects |
| ClassLoader Explorer | Defining-loader tree, loaded classes, URLs and code sources, duplicate definitions, package overlaps, weak collection history, and HPROF memory navigation |
| VM environment | VM arguments, redacted system properties, command line, and classloader inventory |
| Session snapshot | One ZIP containing metrics, environment, class and classloader inventories, load events, thread analysis, and a thread dump |
| Investigation Cases | Portable `.jpisession` recordings with selected bytecode, runtime observations, notes, and offline analysis |
| Evidence Graph | Follow observed calls, static references, correlations, and explicitly marked inferences |
| Network activity | Live process-owned TCP/UDP IPv4/IPv6 endpoints, states, filtering, and open/close timeline |
| Native symbols | Offline PE, ELF, PDB, DWARF, and MAP analysis with C++ demangling, source locations, RTTI, and virtual-table discovery |
| Plugins | Versioned Java API for trusted JAR extensions that add tabs, bytecode tools, deobfuscators, exporters, hook profiles, and decompilers |
| Memory scanner | Search, refine, and explicitly confirm writes to another Windows process |
| DLL injector | Optional compatibility tool for loading a user-selected DLL on Windows |

The interface uses FlatLaf with a focused sidebar workspace instead of nested utility windows. Java sources use RSyntaxTextArea for syntax highlighting, line numbers, folding, occurrence marking, and bracket matching. All slow operations run outside Swing's event-dispatch thread.

## Features

<details>
<summary><strong>Optional native JVMTI backend</strong></summary>

Open <strong>Native JVMTI</strong> under Advanced to load a trusted, SHA-256-verified native backend through the JVM's supported agent API, or bind a library already started with <code>-agentpath</code>. Inspect its real capabilities, then click <strong>Browse with JVMTI</strong>. Loaded classes provides an explicit <strong>Instrumentation / JVMTI</strong> selector for enumeration, decompilation input, and class dumps. Once bound, class patch activation and rollback use JVMTI <code>RedefineClasses</code> while retaining schema validation and patch history. The native panel can also aggregate bounded instance counts and shallow byte sizes for a selected class. Its <strong>Raw memory</strong> tab uses a common Windows/Linux engine to list regions, read bytes, conditionally patch writable data and undo the last patch. Each transfer is limited to 1 MiB, application threads keep running, so memory patches are not atomic. Instrumentation remains available for the rest of the inspection and tracing features.

The optional C++17 agent uses <code>Agent_OnLoad</code>/<code>Agent_OnAttach</code>, <code>GetLoadedClasses</code>, and bounded <code>ClassFileLoadHook</code> capture. The <strong>Class interception</strong> tab starts continuous observation, reports evictions and exports captured class bytes, one-shot retransformation remains available. Disconnect stops the stream and clears its buffer. Automatic saving writes numbered class files and a manifest in a new target-side directory, using a bounded background queue and a configurable class-data quota. Stop and disconnect drain the queue. Check archive counters for dropped events or filesystem errors. Native code can crash a target; loading is confirmed explicitly and the library remains resident until JVM exit. A matching checksum is not publisher authentication.

Windows/Linux native resources are built separately with CMake and embedded in release JARs. Java-only builds need no native compiler. Default dynamic loading uses <code>VirtualMachine.loadAgentPath</code>, which follows the JVM's Attach API and agent loading policy, the compatible Java-agent connection remains available when native loading fails. If dynamic agent loading is disabled, startup loading with <code>-agentpath</code> remains supported. For controlled Windows/Linux x86_64 JVMs, <strong>Load with native injection</strong> or <code>ImprovedAttachService.enableNativeBackendWithInjection</code> explicitly selects the JNI injector with Attach API fallback. Windows uses <code>CreateRemoteThread</code> and <code>LoadLibraryW</code>, then a separate initialization thread; Linux uses ptrace and a pthread worker. Both discover the target JVM and explicitly invoke <code>Agent_OnAttach</code> after loading the library. Native attach can bootstrap the existing authenticated protocol directly through JVMTI without a Java agent. Tunnel sessions bind an already loaded library using its target-side path and hash.

For an already-running JVM with <code>-XX:+DisableAttachMechanism</code>, connect to an owner-provisioned startup listener with <code>connectPreloadedAgent</code>. Optional <code>reconnect=true</code> permits later reconnection using the existing token and endpoint. This Java-agent transport works on Windows, Linux and macOS, startup native libraries additionally enable JVMTI on supported native platforms. An owner-provisioned native agent can also start this protocol without <code>-javaagent</code>. For an unprepared Windows/Linux x86_64 JVM, use <strong>Native attach...</strong> and enter its PID. This explicit OS injection path can initialize communication with Attach disabled when the operating system permits access.

</details>

<details>
<summary><strong>Target fingerprinting</strong></summary>

Open <strong>Target fingerprint</strong> after attaching. Enter exact binary class names, one per line or comma-separated, and click <strong>Capture / Compare</strong>. The capture shows the main launch class or JAR, Java version, loaded-class count, stable classloader hierarchies, selected SHA-256 bytecode hashes, and a deterministic <code>JPI-...</code> identifier. With an empty selection and no workspace owners, JPI attempts to hash the main class.

Click <strong>Use as workspace baseline</strong> to bind the capture to the deobfuscation workspace. Its JSON export and automatic workspace save retain the baseline and the debugger's current breakpoint specifications. Attaching to another target automatically captures and compares the baseline's selected classes. <strong>Import baseline</strong> loads a fingerprint or workspace JSON without importing its mappings; <strong>Export fingerprint</strong> saves the current capture independently. Importing a mapping workspace with Replace also restores its baseline. Merge preserves an existing baseline.

The comparison includes:

- Percentage of baseline catalog definitions still present, matched by class name and loader-type hierarchy
- A separate count of selected bytecode hashes that actually match
- Mapping review when an owning class changed, disappeared from the loaded catalog, or a selected member signature no longer exists
- Saved/current method and source-line breakpoint location checks
- Explicit Unverified states for missing bytecode, absent line symbols, wildcard breakpoints, truncated catalogs, and ambiguous loader definitions
- A warning in Deobfuscation with a link by name to the detailed comparison workspace

Capture hashes at most 128 definitions, capped at 4 MiB per class and 32 MiB total bytecode. Baseline and breakpoint classes are prioritized, followed by explicit selection and mapping owners. Extra mapping owners remain unverified instead of being declared compatible. Catalog capture is capped at 50,000 loaded entries and the response is kept below 8 MiB. Array and primitive classes are excluded from the definition catalog, but remain part of the JVM's total loaded-class count. Member metadata is capped at 1 MiB per selected class. Capture uses JPI's existing class-byte retrieval, which can retransform selected modifiable classes when bytes are not cached.

This is a build-comparison aid, not proof of full binary equivalence. Dynamic class loading, unloading, runtime patches, probes, Java versions, and capture timing can change fingerprints. A missing class may simply not be loaded yet; its breakpoint is reported as Not loaded rather than definitively broken. Classloaders with identical type hierarchies are deliberately treated as ambiguous. Bytecode-index breakpoints require a debugger reconnect to validate their indices. Breakpoint specifications are retained for comparison only and are not installed or triggered automatically. Tiny, TSRG, and ProGuard exports do not carry fingerprint metadata.

</details>

<details open>
<summary><strong>JVM attach foundation</strong></summary>

- Standard `VirtualMachine.loadAgent` attach instead of `CreateRemoteThread` + `DllMain`
- Early `-javaagent` launch mode for applications that disable late attach
- Manual one-use early-agent argument for IDEs, build tools, application servers, and custom launchers
- Agent-server mode and desktop client mode for inspection through SSH or another local port-forwarding tunnel
- One distributable shaded JAR with controller and agent manifests
- Loopback-only socket, random session token, protocol magic, version, and payload limits
- Minimal agent thread, the GUI never runs inside the target process
- Re-attach support and deterministic disconnect handling

</details>

<details>
<summary><strong>Exception Analyzer</strong></summary>

Attach to a target JVM with Java 14+ and JFR available, open <strong>Exception Analyzer</strong>, set the recording duration and count window (30 seconds by default), then click <strong>Start recording</strong>. Exercise the application and select an exception type to inspect its observed locations and creation stacks. The dashboard refreshes every 1.5 seconds while visible; recording continues when another workspace is open.

- Rolling window event counts and cumulative session totals
- First and last observed timestamps, distinct thread counts, and per-location totals
- Literal case-insensitive type filtering and sortable tables
- <strong>Trace this throw</strong> prepares the selected method in Live tracer and CFG, plus an exception breakpoint in Debugger; it opens Live tracer without starting a probe
- <strong>Open CFG</strong> prepares the same targets and opens Bytecode CFG; click Analyze CFG there
- <strong>Prepare exception breakpoint</strong> opens Debugger with the exception type selected; review scope and suspend policy, connect JDWP if necessary, and click Add
- Explicit defining-loader selection when more than one live class definition matches the observed method
- Stop, automatic duration limit, and Clear that replaces the stream generation to discard buffered events without comparing JFR timestamps to the wall clock; the original recording deadline is preserved, with a short capture gap during stream replacement

This aggregates <code>jdk.JavaExceptionThrow</code>, which also covers Java errors. JPI additionally enables <code>jdk.JavaErrorThrow</code> for compatibility with the exception timestamp dependency in JDK 25, but does not aggregate that overlapping stream. Exception throttling is explicitly disabled; retention remains bounded. Some JDK versions can still emit multiple construction events for a single Error, so counts represent JFR events, not unique throwable objects. Despite the event name, HotSpot emits these events when exceptions are created, not for every subsequent <code>athrow</code>. A caught exception can appear, an object created but never thrown can appear, and repeatedly throwing the same object is not counted repeatedly. Locations describe creation stacks, not guaranteed throw instructions; navigation uses the first non-constructor caller in the recorded stack. Use a debugger exception breakpoint to confirm the actual throw site. JFR delivery is asynchronous and counts are diagnostic observations, not a complete exception audit; stopping can omit buffered events. Recording exception stacks can add noticeable overhead in exception-heavy applications.

Retention is bounded to 256 exception types, 32 locations per type (512 globally), 128 distinct thread IDs per type, 50,000 rolling events, 48 stack frames, and 8,192 characters of stack text per location. Snapshot rows are capped at 8 MiB, safely below the protocol payload limit. Window counts cover up to 300 seconds and can undercount after eviction. Dropped/evicted/omitted details are displayed, and thread counts show <code>+</code> when capped. Location counts are session totals. Exception messages, objects, and arguments are not included in JPI snapshots or sent to the desktop, and application getters are not called. Native JFR buffers and temporary recording chunks can still contain the event's exception message, so use recording only with appropriate access to target data. JFR loader identifiers are not treated as live definition identifiers.

</details>

<details>
<summary><strong>Thread Analyzer and Deadlock Inspector</strong></summary>

Thread Analyzer turns the basic thread dump into a continuously updated diagnostic workspace:

- Detect JVM monitor and ownable synchronizer deadlocks and identify every thread in the cycle
- Connect waiting threads, lock identities, and lock owners in a dedicated dependency graph
- Rank hot threads using CPU time consumed between snapshots
- Track cumulative blocked and waiting counts and time when JVM contention monitoring is available
- Distinguish parked, blocked, waiting, native, suspended, daemon, and non-daemon threads
- Preserve bounded state transitions plus first-observed and disappearance times for thread lifecycles
- Inspect stack frames, held monitors, held synchronizers, and the exact lock owner for any selected thread
- Publish new thread, ended thread, and deadlock events to Runtime Timeline
- Export the current structured analysis as `thread-analysis.tsv` in a session snapshot

Attach to a JVM, open <strong>Thread Analyzer</strong>, and exercise the target application. Auto refresh captures a snapshot every 1.5 seconds. Sort by CPU to find hot threads, select a row for its stack and held locks, open <strong>State history</strong> to follow transitions, or open <strong>Lock graph</strong> to inspect contention and deadlock cycles. Use <strong>Clear history</strong> to begin a clean observation window.

</details>

<details>
<summary><strong>Java Flight Recorder profiler</strong></summary>

- Start a 15, 30, 60-second, or custom recording against the attached JVM
- Capture any combination of CPU samples, sampled allocations, locks, exceptions, GC, thread lifecycle, and file or socket I/O
- Build interactive flame graphs from recorded stack traces without instrumenting application methods
- Rank allocation classes, lock types, thrown exception classes, GC causes, threads, files, and socket endpoints
- Show event totals, sampled bytes, blocked time, GC time, and I/O bytes with category-specific formatting
- Stop a recording early and analyze the captured interval immediately
- Keep JFR storage capped at 128 MiB, analysis capped at 250,000 events, stack paths capped at 64 frames, and displayed results capped at 300 per category
- Parse the recording inside the target and send only bounded aggregate data through the authenticated JPI protocol
- Publish recording start and completion markers to Runtime Timeline
- Detect targets without JFR and report the unsupported state without affecting other JPI features

Attach to a JVM, open <strong>Profiler</strong>, select the categories and duration, then click <strong>Start recording</strong>. Exercise the target application during the recording. JPI automatically loads the report when the timer finishes. Open CPU to find hot execution paths, Allocations to find high-volume types and allocation callers, Locks for contention, Exceptions for frequently thrown types, GC for pause causes, Threads for lifecycle and sleep activity, or I/O for file and socket traffic. Click a flame block to inspect its exact contribution.

The profiler runs independently from Live Tracer, API Hooks, File Monitor, field tracing, and runtime patching because it uses JVM-native JFR events instead of class transformation. This makes it suitable for longer diagnostic sessions and for finding methods that are worth investigating with the more precise JPI instrumentation tools.

</details>

<details>
<summary><strong>Investigation sessions</strong></summary>

- Start from a URL, endpoint, error message, token name, license marker, or another interesting constant
- Correlate constant-pool matches with the exact methods that load matching strings
- Rank candidate entry points with a bounded confidence heuristic based on match quality, semantic markers, method names, and runtime evidence
- Preserve exact classloader-specific identifiers so every suggested action targets the correct loaded definition
- Refresh existing Live Tracer evidence and promote methods that were actually executed
- Show captured caller stacks as runtime paths from the application entry point to the investigated method
- Automatically expand a bounded set of top-ranked entry points into connected call graph paths
- Detect supported crypto and network API references and keep static references separate from observed edges
- Suggest classloader-resolved application methods as trace points without installing probes automatically
- Export the assistant report, graph edges, API findings, confidence scores, and limitations as Markdown
- Cancel exploration between requests and keep target methods untouched
- Load detailed fields, types, constants, and CFG for the selected candidate
- Prepare the selected method directly in Live Tracer, Xrefs, or Bytecode CFG without searching for it again
- Install an explicit 30-second CFG probe and correlate branch blocks with live target-block hit counts
- Limit automatic expansion to 5 seeds, 16 Xrefs requests, depth 3, 80 graph nodes, 200 edges, and a 30-second soft deadline

### Investigation Cases

Open **Investigation Cases**, choose **New investigation**, name the case, and click **Start recording**. Run the action you want to observe, and use **Capture selected classes** to save bytecode for the exact class definitions you want to inspect later. **Stop recording** collects the final runtime snapshots. Click **Save case** and reopen the `.jpisession` file with **Open offline**.

An opened case can be searched and inspected without a target JVM. Saved classes support read-only decompilation, static Xrefs, and CFG. The case also keeps recorded observations, mappings, editable notes and bookmarks, and reports you add explicitly. Recording does not start probes or run application code. Sensitive runtime details are off by default. See [Investigation Cases](docs/investigation-cases.md) for privacy, coverage, and limits.

### Automatic Investigation Assistant

Open **Investigation**, enter a marker such as `api.example.com/v2/login`, and click **Investigate**. The **Assistant** tab shows the stages: constant search, method users, ranking, graph expansion, trace suggestions, crypto references, and network caller references. It generates connected likely execution chains with a deterministic heuristic score and an observed-edge count. The exported report includes the complete bounded edge list.

Select a suggested method and click **Prepare selected probe** to open Live tracer. Review capture limits, click **Start probe**, and exercise the target. Return to Investigation and click **Refresh runtime** to rerun the bounded assistant with fresh evidence. Use **Entry points and CFG** for the full ranked candidate table, detailed Xrefs, and branch inspection. **Export report...** saves Markdown locally; **Cancel analysis** stops after the current request finishes.

The assistant is not an AI chat and does not execute target methods or install instrumentation. Static graph edges show possible calls, not branch order. Separate crypto and network calls are not stitched into a fabricated sequential path. Even a chain whose edges were all observed is not proof that they occurred in one invocation. Confidence is a ranking score, not a probability. Runtime evidence inherits the existing tracer's name-based aggregation and coverage limits.

JDK, JPI agent, and recognized API-library methods are graph boundaries, not recursively inspected internals. Unresolved or ambiguous classloader references remain visible but are not expanded or suggested as probes. Entry-point, depth, node, edge, request, time, and bytecode-availability limits can produce a partial report. The 30-second budget is checked between requests; an in-flight bounded reverse scan may finish later. Each seed's reverse scan retains the existing 5,000-class, 1,000-result, and 10-second limits. Unsupported APIs and reflection-only paths may not be discovered.

Open <strong>Constant search</strong>, search for a value such as <code>https://api.example.com/license</code>, and click <strong>Investigate</strong>. JPI opens the Investigation workspace with ranked method-level users and interesting related constants. Select an entry point and click <strong>Analyze selected</strong> to load its Xrefs and CFG. Use <strong>Prepare tracer</strong>, perform the action in the target, then return and click <strong>Refresh runtime</strong> to add observed calls and caller paths to the same report. Use <strong>Trace branches 30s</strong> when branch-level evidence is needed.

Confidence is an analysis aid, not a correctness guarantee. CFG target-block hits approximate taken branch counts when several edges can reach the same target. CFG and method probes can be active on the same class definition.

</details>

<details>
<summary><strong>Interactive JVM debugger</strong></summary>

- Launch an executable JAR suspended before its main method through the JDK JDI launching connector
- Attach to an existing authorized JDWP endpoint by host and port
- Select an already running local JVM by PID when it was started with JDWP in server mode
- Add method-entry, source-line, or exact bytecode-index breakpoints before or after a class is loaded
- Add caught and uncaught exception breakpoints for an exception type and its subclasses
- Keep pending breakpoints and install them when the matching class is prepared
- Suspend the event thread or the complete VM, pause manually, continue, and explicitly release every debugger suspension with Resume All
- Step into, over, or out by source line or by the smallest available JVM instruction location
- Inspect suspended threads, call frames, exact source line, source path, bytecode index, and nearby bytecode bytes
- Browse grouped this, arguments, locals, static fields, instance fields, and arrays with lazy expansion limited to depth 3 and 100 children per node
- Edit compatible local, field, array, primitive, String, and null values while execution is suspended
- Evaluate literals, local names, this, field-access paths, array length, and expressions such as <code>args[0].field</code> without invoking arbitrary target methods
- Force an early return from the top frame when the target JVM exposes that capability
- Publish debugger stops, steps, exceptions, pauses, resumes, value changes, and force returns to Runtime Timeline
- Create method breakpoints directly from Loaded classes, Xrefs, Live Tracer, and Investigation
- Convert a selected CFG block's executable instruction ordinal into its exact JVM bytecode index and create a breakpoint at that location
- Send the currently selected debugger frame directly to Live Tracer
- Persist watch expressions and arm conditional field modification data breakpoints from the Watches tab
- Open an existing breakpoint, enable or disable it, remove it, or change its suspend policy

Open <strong>Debugger</strong> and choose <strong>Launch with debugger...</strong> to start an executable JAR under JPI control. Add breakpoints before clicking <strong>Continue</strong> if execution must be observed from startup. For an existing JVM, start it with an authorized JDWP listener such as <code>-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5005</code>, then use <strong>Attach JDWP...</strong>. An ordinary JPI agent attachment does not silently enable debugging and the Debugger view reports that distinction.

Double-click a breakpoint row to enable or disable it. Use <strong>Open location</strong> to load its coordinates and select a matching suspended frame when one exists. Use <strong>Change suspend...</strong> to switch an existing breakpoint between the current thread and all threads. Right-click an editable variable and choose <strong>Set Value...</strong>. Object fields and array entries are fetched only when their tree node is expanded.

When an Instrumentation session is connected to the same target, selecting a debugger frame also loads a CFR method view beside its exact JDI location. Decompiled lines are clearly treated as an analysis view and never used as source breakpoint coordinates. Duplicate binary names from different classloaders are not guessed. In that case JPI keeps the exact JDI location visible and asks the user to open the matching definition in Loaded classes.

Forced return applies only to the selected top frame. The confirmation explicitly warns that the rest of the method is skipped, finally blocks may not execute, and target state can become inconsistent.

<strong>Watch Expressions</strong>

1. Connect the debugger, stop at a breakpoint or click Pause, then select a suspended thread and stack frame.
2. Open the <strong>Watches</strong> tab beside <strong>Source / evaluate</strong> and click <strong>Add watch...</strong>. Enter an expression such as <code>session.token</code>, <code>player.health</code>, <code>config.debug</code>, or <code>args[0]</code>. The Evaluate bar also has an <strong>Add watch</strong> shortcut.
3. Watches refresh when a stop selects a frame, when the selected frame changes, or when Refresh is clicked. Each expression reports errors independently, so an out-of-scope local or null path does not hide the other values. Resume and disconnect clear displayed values but retain the expression list.
4. To stop on writes, select a watch that ends in a real field and click <strong>Break when...</strong>. Choose <strong>Value changes</strong> or <strong>Comparison</strong>. For <code>player.health</code>, enter <code>&lt; 5</code> in the comparison field, not the entire expression. Other examples are <code>== false</code>, <code>!= null</code>, and <code>== "ready"</code>. Select event-thread or all-thread suspension and confirm.
5. Continue execution. A matching data breakpoint opens the writer's suspended frame and reports the current and proposed values. Use <strong>Enable / disable</strong> or <strong>Remove data breakpoint</strong> in the active list to control the request.

Only the expression list is saved, atomically, to <code>~/.jpi/watches.txt</code>. Values, object handles, and active data breakpoint bindings are not persisted. The list supports up to 100 expressions of up to 2,048 characters each. The file uses Base64 encoding for line-safe storage, not encryption. Do not enter sensitive string literals unless storing their expression text locally is acceptable.

Watches use the existing restricted evaluator: literals, locals, <code>this</code>, static fields of the selected frame's class, field paths, array elements, and array length. No arbitrary method calls, getters, arithmetic, or class-qualified static lookup are executed. <code>cache.entries.size</code> works only if the underlying object really has a field named <code>size</code>; <code>size()</code> is not invoked. Missing local-variable debug symbols can make local names unavailable.

Data breakpoints require the target JVM's field modification watchpoint capability and a suspended frame at installation time. They bind once to the resolved defining field and, for instance fields, to that object's ID. The same field in another classloader or object is not treated as the selected field. Reassigning <code>player</code> does not move an existing <code>player.health</code> breakpoint to the new object: remove and re-arm it. Local variables, array elements, array length, and arbitrary expressions do not support JVM field watchpoints. Changes to the internals of a referenced object are not changes to the containing field. Object IDs are compared by identity, while strings are compared by content and numeric values without integer precision loss.

JDI reports modifications <strong>before</strong> the instruction commits. The watch table therefore still shows the old field value while the active data breakpoint row and Runtime Timeline report the pending new value. A condition tests that proposed new value; it does not stop merely because the current value already matches, and it can match repeated assignments of the same value. <strong>Value changes</strong> skips equal assignments. JDI debugger value edits do not produce modification watchpoint events. There are at most 100 active data breakpoints, which are removed on debugger detach. Observing hot fields can be expensive: nonmatching writes still cause a short debugger event suspension before automatic resume. Thread-only suspension does not freeze unrelated writers; use all-thread suspension when a consistent multi-thread snapshot is required. Condition errors disable the affected data breakpoint and keep the event suspended for inspection.

</details>

<details>
<summary><strong>Call graph heatmap</strong></summary>

- Reuse Live Tracer instrumentation while keeping graph statistics separate from bounded Time Tunnel events
- Count every invocation and completed call for an active method probe even when full event capture uses sampling or rate limits
- Accumulate inclusive total time, average time, exception count, active-probe state, and unique observed callers per method
- Capture outgoing bytecode calls with exact JVM descriptors and distinguish reflective edges
- Scale edge width logarithmically by call count so both low-frequency logic and hot loops remain readable
- Color nodes by calls, total time, average time, or exceptions
- Filter by class, method, descriptor, minimum call count, and a bounded maximum number of visible nodes
- Keep complete metrics in the agent while limiting the rendered graph to at most 500 selected nodes
- Inspect sorted incoming and outgoing edges for a selected method and copy its complete report
- Pause desktop refresh without stopping collection or reset accumulated statistics without removing active probes

Start one or more probes in <strong>Live tracer</strong>, perform the target action, and open <strong>Call graph</strong>. Use <strong>Minimum calls</strong> to hide one-off framework noise. Select <strong>Total time</strong> or <strong>Average time</strong> when a frequently called method is cheap but a rare method is slow. Click a node to inspect its callers, callees, failures, and exact descriptor.

Method timing is inclusive and measures time from entry to return or uncaught exception. A method observed only as a callee has an edge count but no timing until it receives its own Live Tracer probe. Incoming callers discovered from an uninstrumented root stack follow the existing sampled caller evidence, while edges emitted by instrumented caller bytecode are counted for every invocation.

</details>

<details>
<summary><strong>Runtime timeline</strong></summary>

- Reuse events already collected by Live Tracer, Automatic API Hooks, Network activity, Loaded classes, Static fields, and session snapshots
- Represent traced invocations as separate entry and completion events with the original call ID and parent call ID
- Resolve every traced invocation to its root call and associate API events on the same thread within a bounded time window
- Associate network and class-load events with the closest trace call only when they fall inside a narrow time window
- Add a manual action marker before clicking or performing an operation in the target application
- Re-evaluate correlation when later trace events arrive, allowing an earlier action marker to join the resulting call
- Filter all sources at once by method, class, endpoint, thread, text, or root call ID
- Pause rendering without stopping collection, show only correlated evidence, and copy complete event details
- Retain at most 20,000 deduplicated events per attached session
- Watch static field changes only for an explicit class filter and publish old and new values to the same timeline

Open <strong>Runtime timeline</strong>, click <strong>Add action marker...</strong>, describe the action, and then perform it in the target application. Active Live Tracer probes and API Hook profiles continue collecting through their existing bounded pipelines. Events sharing a traced call show the same root identifier such as <code>#142</code>. Use that identifier in the filter to isolate the complete runtime path around one action.

Call ID is the strongest correlation. Thread and time correlation is labeled separately in event details. Network and class-load events do not expose a target JVM thread through their current data sources, so their time-only relationship is evidence of proximity, not proof of causation.

</details>

<details>
<summary><strong>Class diff and patch history</strong></summary>

- Compare Original / Current, Current / Modified, Original / Modified, or a historical patch's before / after definitions
- Show source changes and canonical ASM bytecode changes with additions in green, deletions in red, and optional three-line context
- Use the selected embedded decompiler for source comparisons; bytecode comparisons remain available when decompilation fails
- Compile a full Java draft or the selected Method patch body without applying HotSwap; preview the hex draft from the main class editor as well
- Record successful source, method, raw-bytecode, and rollback operations in one session-wide history with classloader-specific identifiers, timestamps, sizes, and SHA-256 fingerprints
- Restore the state before a selected patch, with explicit confirmation and stale-current-definition rejection
- Compute comparisons outside the UI thread and copy the displayed source or bytecode diff

In <strong>Loaded classes</strong>, select a class and click <strong>Class diff / History</strong>. Choose a version pair at the top. Edit <strong>Modified source</strong> and click <strong>Update diff</strong> for a textual preview, or <strong>Preview Java source</strong> to compile it and inspect its bytecode. <strong>Preview method body</strong> uses the method and body selected in the main class editor when the window opened. <strong>Preview hex draft</strong> uses that editor's hex snapshot. These controls do not apply patches; use the existing Apply controls in the main editor when ready. Reopen the window to pick up a different method or hex draft.

The bottom table lists patches across all classes. Select a row to inspect its before / after definitions, then click <strong>Rollback selected patch</strong> to restore the class state before that operation. Later changes to that same class are replaced, not selectively undone. Other classes are unaffected. Rollback itself becomes another history entry. Use <strong>Refresh</strong> if a class changed after its preview was loaded.

Original means the first bytecode captured by JPI, which may already include transformations made before attach. History is in-memory for the agent session, limited to the latest 100 operations and 64 MiB of before / after snapshots globally; evicted entries cannot be restored. Temporary JPI probes are not included in patch snapshots or in the normal Current view. Applying or rolling back a patch reapplies compatible active probes. If a probe cannot be reapplied, JPI rejects the change without disabling it. Bytecode comparisons omit debug lines and stack-map frames and are textual instruction comparisons, not semantic equivalence proofs. Alignment uses bounded lookahead rather than an unbounded minimal-edit algorithm. Diff inputs are limited to 2 million characters per side, disassembly to 2 MiB classes, and coloring to the first 20,000 displayed lines.

</details>

<details>
<summary><strong>Difference tracing</strong></summary>

- Record named BASELINE and ACTION captures, such as Login fail and Login success, without creating a separate target-side event system
- Reuse structured Live Tracer and Automatic API Hook events already published to Runtime Timeline
- Optionally instrument one selected method with bounded, ordered basic-block transitions for exact branch comparison
- Count distinct methods common to both runs and methods observed only in one run
- Inspect per-method invocation counts and keep changed counts visible even when both runs call the same method
- Hide common noise with a 0-100% slider, defaulting to 95%, and see the exact number of matched calls hidden
- Aggregate method rows instead of rendering thousands of individual calls; compare captures outside the UI thread
- Compare return values and thrown exceptions by method and invocation order
- Compare ordered API calls together with their application callers
- Show the first observed divergence in timestamp-ordered method, result, exception, API, and CFG evidence, including routes such as <code>B4 -&gt; B7</code> against <code>B4 -&gt; B5</code>
- Keep at most 20,000 CFG transitions per run and report through the existing bounded desktop timeline
- Copy a compact text report containing metrics, the first divergence, and every detected change

Open <strong>Loaded classes</strong>, decompile a class, select a method in <strong>Method patch</strong>, and click <strong>Compare runs</strong>. Start any wider Live Tracer probes or API Hook profiles that should contribute to the comparison. In <strong>Difference tracing</strong>, name the BASELINE and ACTION captures, click <strong>Record baseline</strong>, perform the baseline action, and stop the recording. Repeat with <strong>Record action</strong> after changing the input or state. JPI compares both captures automatically. Use <strong>Methods</strong> to find methods unique to either run or with changed counts, and <strong>Behavioral differences</strong> for returns, exceptions, branches, and API differences. <strong>Copy report</strong> includes capture names and unique-method lists.

<strong>Hide common</strong> hides matched invocation counts only for methods with equal counts and no observed return or CFG differences. At 100% these common method rows disappear; changed and unique methods and all behavioral differences remain visible. Visible counts for common rows describe the remaining calls after filtering, not the original totals. The percentage applies to the total eligible call count, rounded down, with deterministic method-name ordering. It is a presentation filter, not target-side sampling. First divergence compares observed event order, not causality: concurrent scheduling, sampling, and bounded or missing evidence can affect the result.

The selected method is used for ordered CFG evidence. Clear <strong>Capture ordered CFG branches</strong> when only method, return, exception, and API evidence is needed. CFG block probes can run alongside method probes. Method and API counts describe the explicitly active probes and profiles, not every method executed by the JVM.

</details>

<details>
<summary><strong>Inspection and diagnostics</strong></summary>

- Instrumentation-backed inventory that preserves duplicate names from different classloaders
- Debounced background filtering across the complete class index with at most 500 Swing rows rendered per page
- Load-time transformer for dynamically defined classes and bounded original-bytecode retention
- Live definition/retransformation timeline with loader, byte size, and timestamp
- Retransformation-backed bytecode fallback for classes loaded before late attach
- Selectable CFR 0.152, Vineflower 1.12.0, and Procyon 0.6.0 class decompilation with all engines embedded
- SHA-256 and byte-size fingerprinting for selected definitions
- Bounded global constant-pool search without initializing application classes
- Java source compilation inside the target JVM with live class redefinition
- Structural compatibility validation before HotSwap and rollback to the first captured definition
- Method-only body replacement without recompiling incomplete CFR output
- Interactive hexadecimal class editing and validated replacement `.class` imports
- Java syntax highlighting in decompiled sources and the live executor
- Heap, non-heap, GC, thread, class-loading, runtime, and uptime metrics
- Monitor/lock-aware thread dumps and deadlock detection
- Process-owned TCP/UDP endpoint inventory and live connection timeline on Windows
- Portable ZIP session snapshots for comparison and offline analysis
- Bounded static-field inspection with failures isolated per field

</details>

<details>
<summary><strong>Runtime Java HotSwap</strong></summary>

- Decompile a selected definition, edit normal Java source, and apply it while the application keeps running
- Select one existing method and compile its body with real javac, with Javassist retained as a compatibility fallback
- Load the current implementation automatically after selecting a method
- Use the selected decompiler and the JVM descriptor parameter count to select an overload
- Convert decompiler parameter names to stable `$1`, `$2`, and following values understood by both patch backends
- Keep the apply action available after the implementation loads and report parser or JVM errors when a patch is attempted
- Use `$0` for the current instance, `$1`, `$2` for parameters, and `$$` for all parameters
- Continue using method patches when a decompiler reports missing dependencies or emits invalid full-class source
- Compile against the target JVM, loaded class definitions from the selected classloader, and bundled javax.annotation compatibility types
- Validate class name, superclass, interfaces, modifiers, fields, and method signatures before applying changes
- Keep the first captured definition separately from the active definition
- Restore the original definition with one confirmed rollback action
- Preserve duplicate class names by targeting the selected class and classloader identity
- Reject source that generates extra nested or anonymous class files
- Edit a complete class file as hexadecimal bytes or import a replacement `.class` produced by Recaf, ASM, or another editor
- Validate raw bytecode against the active class schema before sending it to the JVM

Standard JVM HotSwap is intentionally limited to method-body changes. Adding or removing fields or methods, changing descriptors, changing hierarchy, and redefining unmodifiable or hidden VM classes is rejected.

The full-source mode depends on valid Java emitted by the selected decompiler. Obfuscated applications can contain missing annotations, unresolved generics, synthetic variables, or decompiler artifacts that make the whole class impossible to compile. In that situation use **Method patch**. It reads the method list directly from bytecode and compiles only the selected body in the context of the existing class.

Selecting a patchable method decompiles it with the selected engine and places the current body directly in the editor. The apply action becomes available as soon as the implementation is loaded. JPI first compiles the body with the compiler from the target JDK or the embedded ECJ fallback, builds a donor method, and uses ASM to transplant only its bytecode into the original definition. Existing lambda implementation methods are mapped back to their original synthetic slots so the class schema stays HotSwap-compatible. Javassist remains available as a fallback for older targets or simple legacy bodies. If extraction fails, JPI loads an editable return-type-aware template. Read-only classes, constructors, class initializers, abstract methods, and native methods display their specific restriction.

The **Raw bytecode** tab displays the current class file as editable hexadecimal bytes. Classes larger than 4 MiB can still be dumped and reapplied through **Apply .class file** without rendering the complete hex document.
The loaded-class browser keeps the complete searchable index in memory but renders no more than 500 rows at once. Search input is debounced and evaluated outside Swing's event thread. Previous and Next controls provide access to every matching page without constructing tens of thousands of Swing list cells.
The decompiler selector is available in the class toolbar:

| Engine | Embedded files | Best use |
|---|---|---|
| CFR 0.152 | **cfr-0.152.jar** | Fast default and focused method decompilation |
| Vineflower 1.12.0 | **vineflower-1.12.0.jar** | Modern Java syntax and readable output |
| Procyon 0.6.0 | **procyon-compilertools-0.6.0.jar**, **procyon-core-0.6.0.jar** | Useful alternative for code that other engines reconstruct poorly |

Changing the engine immediately reloads the selected class and its selected method. The JAR files are stored under **src/main/resources/assets** and extracted only to temporary files while JPI is running.

</details>

<details>
<summary><strong>Live Behavior Tracer</strong></summary>

- Instrument a selected loaded method without restarting the target
- Capture arguments, return values, uncaught exceptions, duration, thread, caller stack, and object identity
- Keep a bounded Time Tunnel of concrete invocations with exact timestamps and parent call IDs
- Build an interactive call tree when traced methods invoke other traced methods
- Double-click a Time Tunnel or call-tree event to prepare that exact definition and method as the next probe
- Filter calls with <code>$N == null</code>, <code>$N != null</code>, <code>$N.contains("text")</code>, return-value comparisons, exceptions, thread names, and duration comparisons
- Combine filters with <code>&amp;&amp;</code>, for example <code>$1.contains("token") &amp;&amp; duration > 10ms</code>
- Limit overhead with sampling, per-method rate limits, event caps, value limits, array limits, stack depth, and automatic expiration
- Warn when a high-frequency method causes a large number of events to be dropped
- Remove only the tracer's instrumentation when a probe stops or expires

Open **Loaded classes**, select a modifiable class and method, then click **Trace method**. JPI opens the Live tracer with the exact classloader-specific definition selected. Choose capture fields and safety limits, optionally enter a condition, and start the probe. New calls appear in the Time Tunnel and call tree while the application continues running.

The tracer does not call arbitrary application toString implementations while rendering captured objects. Strings, primitive wrappers, enums, arrays, and byte arrays receive bounded representations. Other objects are represented by type and identity. Replay is intentionally not automatic because invoking an observed method again can repeat network, file, state, or payment side effects.

Bootstrap classes, constructors, class initializers, native methods, abstract methods, and JVM-unmodifiable classes are excluded from the current tracer backend. Application and child classloaders must be able to resolve the JPI trace runtime.

</details>

<details>
<summary><strong>Why is this value this?</strong></summary>

- Select a static field directly from <strong>Static fields</strong> or enter any declaring class and field name manually
- Resolve the exact JVM field descriptor from the loaded declaring class
- Scan up to 10,000 loaded definitions for matching <code>PUTFIELD</code> and <code>PUTSTATIC</code> instructions
- Report writer class, method, descriptor, opcode, source line, and the number of matching instructions
- Instrument only confirmed write instructions instead of tracing every invocation of every candidate method
- Capture the previous value, new value, receiving object identity, target thread, exact writer, and bounded caller stack
- Attach the current Live Tracer call ID when the write occurs inside an active traced path
- Publish every captured transition to Runtime Timeline for correlation with API, network, class-load, and action-marker events
- Limit events, rate per second, value length, stack depth, writer classes, and probe lifetime
- Avoid calling application <code>toString()</code> methods while rendering values
- Remove field-write instrumentation when the probe stops or expires without removing other active layers

Open <strong>Static fields</strong>, inspect a narrow class filter, select a row, and click <strong>Trace writes</strong>. JPI opens the field-write workspace and performs the static scan automatically. Review the candidate methods, start the bounded probe, then perform the relevant action in the target application. Runtime writes show transitions such as <code>false -&gt; true</code> together with the method and stack that produced the new value.

For instance fields that are not present in Static fields, open <strong>Field writes</strong> directly and enter the declaring binary class name or exact class ID plus the field name. Static analysis remains available when a writer class cannot be modified. Dynamic capture requires modifiable non-bootstrap writer classes whose classloaders can resolve the JPI field runtime.

</details>

<details>
<summary><strong>Trace this value</strong></summary>

Trace value correlates existing bounded evidence instead of applying a JVM-wide taint transform:

- Keep field-write and Live Tracer histories after their event queues are consumed by the regular panels
- Match a selected value in field assignments, trace arguments, return values, and exceptions
- Connect writer methods to fields and nested calls through captured call IDs
- Use thread and timestamp data as a fallback when a call ID is unavailable
- Search static bytecode Xrefs for the same string or endpoint
- Present the result as a provenance chain with runtime evidence and a separate static-users table
- Publish each investigation to Runtime Timeline

Start a field-write or Live Tracer probe, exercise the target application, then open <strong>Trace value</strong> and enter a value such as <code>"abc123"</code>, <code>abc123</code>, or an object identity. You can also select a captured row in <strong>Field writes</strong> and click <strong>Trace value</strong>. The analysis uses the existing bounded history limits, so it remains suitable for long-running targets.

</details>

<details>
<summary><strong>Automatic API Hooks</strong></summary>

- Enable Network, Crypto, Files, Reflection, and Class loading observation without locating methods manually
- Cover Socket.connect, HttpClient.send, URL.openConnection, Cipher operations, MessageDigest.digest, file streams, Files reads and writes, reflection entry points, and class definition APIs
- Instrument application call sites instead of bootstrap JDK classes, preserving compatibility with the JVM classloader boundary
- Record the exact caller class, method, JVM descriptor, thread, invocation kind, and observed API descriptor
- Apply several selected profiles in one bytecode pass per class
- Avoid capturing arguments, keys, payloads, file contents, or other target objects in the default mode
- Bound capture with per-profile event caps, rate limits, maximum class and call-site counts, a scan deadline, and automatic expiration
- Remove only API hook instrumentation when hooks stop or expire
- Double-click an event to open static and dynamic Xrefs for the application caller

Open <strong>API hooks</strong>, select one or more profiles, adjust the safety limits, and click <strong>Start selected profiles</strong>. Perform the interesting action in the target application. JPI shows which application method reached the selected JDK API, even when the surrounding application names are obfuscated. Selecting Crypto, for example, reveals the application callers of Cipher.getInstance, Cipher.init, Cipher.doFinal, and MessageDigest.digest.

The backend never redefines bootstrap JDK classes. It scans safely available bytecode from loaded application classes and inserts balanced, argument-free observation calls directly before matching invoke instructions. Classes whose bytecode is unavailable, cannot be modified, or cannot resolve the JPI runtime are skipped and reported in the setup summary.

</details>

<details>
<summary><strong>File I/O Interceptor</strong></summary>

- Observe Java-level read, write, create, delete, move, copy, open, and truncate operations from application call sites
- Cover common <code>java.nio.file.Files</code>, file stream, <code>RandomAccessFile</code>, <code>FileChannel</code>, and <code>java.io.File</code> entry points
- Record original and normalized paths, exact caller and descriptor, thread, requested byte count, stack, decision, redirect path, and Live Tracer call ID
- Filter events by operation, path, caller, thread, decision, blocked state, or redirected state
- Clear both the visible history and the agent-side pending event queue from the Events view
- Inspect an event and open its caller, Xrefs, CFG, Investigation session, or correlated Runtime Timeline entry
- Create prioritized path and caller glob rules with ALLOW, BLOCK, or REDIRECT decisions
- Redirect matching paths into a selected sandbox root with deterministic path mapping and traversal protection
- Apply rules inside the target before the real file API runs, without waiting for a desktop round trip
- Keep event queues, class scans, transformed classes, call sites, stacks, previews, and desktop history bounded
- Keep content capture disabled by default and expose a separate preview size when it is explicitly enabled
- Restore exact pre-monitor class definitions when monitoring stops or another JPI transformation needs a class

Open <strong>File Monitor</strong>, configure the event cap and optional bounded content preview, then click <strong>Start monitor</strong>. Perform the relevant action in the target application. Select an event to inspect its exact path, caller, stack, payload preview, and Timeline correlation. Click <strong>Create rule</strong> to prefill a rule from that event, select ALLOW, BLOCK, or REDIRECT, then save it. Double-click a rule to edit it, or remove it from the same view. New decisions take effect locally in the agent without restarting the monitor.

REDIRECT maps an absolute source path under the selected sandbox root, so reads and writes to the same original path resolve consistently. BLOCK throws a <code>FileSystemException</code> at the intercepted application call site. Stop the monitor before judging target behavior without interception, because rules are intentionally active while the monitor is running.

This is a Java call-site interceptor, not an operating-system filesystem driver. Native I/O, JNI, memory-mapped writes performed outside covered Java entry points, unavailable bytecode, hidden classes, and classes loaded after the current scan are outside this MVP run. Successful completion and exact bytes read are not inferred from a before-call event. Payload spoofing and interactive ASK decisions are deliberately not presented as stable actions yet.

</details>

<details>
<summary><strong>Xrefs and dynamic call graph</strong></summary>

- Show <strong>Called by</strong> and <strong>Calls</strong> for the selected classloader-specific method
- Analyze <code>invoke*</code>, <code>invokedynamic</code>, field access, referenced types, and loaded constants directly from bytecode
- Scan loaded definitions for reverse callers without initializing application classes
- Add calls observed by Live Tracer to the same method graph
- Mark static references in gray, executed edges in green, reflection paths in yellow, and calls followed by an uncaught exception in red
- Search string and endpoint fragments and return the exact methods that load them
- Double-click a method edge or string result to continue analysis from that method
- Bound reverse analysis to 5,000 classes, 1,000 results, and 10 seconds per request
- Bound the session dynamic graph to 20,000 aggregated edges instead of retaining every call

#### Find usage at runtime and context actions

Right-click a class, method, field, constant result, or observed call to open the shared analysis menu. It is available in Loaded classes, the method selector and its Java editor (under **Analysis**), Xrefs, Live tracer events and call tree, Call graph, Bytecode CFG, Investigation entries, Deobfuscation mappings, Static fields, and Field writes. Tables use the clicked row even when sorted. **Shift+F10** opens the menu for the focused selection.

- **Find static usages** opens incoming method references, instruction-level class usages, field reads and writes, or methods loading a selected string constant.
- **Find runtime usages** opens Xrefs in **Runtime only** mode for a class or method. It queries the existing observed graph without rescanning every loaded class. Empty results mean no matching usage was captured, not that the symbol is unused.
- **Trace this method** prepares its exact JVM name and descriptor in Live tracer.
- **Trace callers / Trace callees** lists available methods from the bounded Xrefs scan. Choose one, review capture limits, and click **Start probe** in Live tracer. Opening the menu never installs probes automatically.
- **Open CFG** selects the same method in Bytecode CFG. Click **Analyze CFG** to build its graph.
- **Add breakpoint** adds a method breakpoint when the debugger is connected, or prepares one for the next debugger connection. JDWP is still required.
- **Watch writes** prepares a field and its descriptor in Field writes. Review the scope and click **Trace writes** to capture changes.
- **Investigate** opens a method directly as a manually selected investigation entry point, or starts a marker search for a class, field, or constant.

Actions are shown only for supported symbol kinds. Mapped names remain display aliases; requests use original names and JVM descriptors. References with only a class name prompt for the defining loader when multiple live definitions exist. Dynamic edges still inherit the tracer's name-based aggregation and incomplete coverage; they are evidence from active probes, not a global record of every JVM call. Runtime field changes remain in Field writes rather than being presented as method call edges.

Select a method in <strong>Loaded classes</strong> and click <strong>Xrefs</strong>. Static results appear immediately. Start a Live Tracer probe on a relevant entry point, perform the action in the target application, then use <strong>Refresh Xrefs</strong> to merge the observed graph. A dynamic incoming caller discovered from a stack frame may not expose a JVM descriptor; double-clicking it resolves the first matching loaded method.

Dynamic edges are collected only inside methods instrumented by Live Tracer. The red state identifies the last observed call site before an uncaught exception left the traced method. It is a useful lead, not proof that the callee itself threw the exception. Reflection is recognized from standard reflection and method-handle frames and call sites.

</details>

<details>
<summary><strong>Bytecode CFG and block tracing</strong></summary>

- Build a control-flow graph directly from the selected method bytecode without depending on decompiled source
- Split instructions into basic blocks and connect fallthrough, conditional, switch, return, throw, and exception-handler edges
- Show source line ranges, bytecode instruction ranges, incoming and outgoing relations, and complete instructions for the selected block
- Calculate the full dominator set and immediate dominator for every reachable block
- Report cyclomatic complexity and statically unreachable blocks
- Render large graphs in a scrollable layered canvas with clickable nodes and backward loop edges
- Install optional low-allocation block counters in the running method
- Display exact aggregated execution counts without capturing arguments, return values, or target objects
- Highlight executed blocks in green, reachable zero-hit blocks in yellow, and statically dead blocks in red
- Automatically remove CFG instrumentation after a configurable 1 to 600 seconds
- Keep the other probes active when CFG tracing stops

Open <strong>Loaded classes</strong>, select any concrete method, and click <strong>CFG</strong>. Static analysis is available for methods in loaded read-only classes as long as their bytecode can be read. Click a block to inspect its dominators, predecessors, successors, and full instruction list.

For runtime coverage, click <strong>Start block trace</strong>, perform the relevant action in the target application, and watch the graph update. A yellow block after at least one recorded hit means the block was reachable in the static graph but was not executed during this trace window. A red block is unreachable from the method entry according to the bytecode graph. Block tracing requires a modifiable non-bootstrap class whose classloader can access the JPI agent runtime.

See [Class transformation coordination](docs/class-transformations.md) for probe composition, patch conflicts, and verification.

</details>
<details>
<summary><strong>Deobfuscation workspace</strong></summary>

- Create a local naming overlay for packages, classes, overloaded methods, fields, and method parameters
- Keep original JVM names and descriptors next to editable aliases
- Attach comments, comma-separated tags, colors, and an enabled state to every entry
- Load only a selected package or class prefix and exclude any comma-separated package prefixes
- Select <strong>Default package only</strong> to include classes without a named package and automatically exclude every named package
- Run scoped AutoMap for selected entry kinds with globally unique <code>class_N</code>, <code>method_N</code>, and <code>field_N</code> aliases
- Leave package renaming disabled by default and enable it explicitly when required
- Preserve manual aliases when AutoMap runs again
- Show mapped names in Loaded classes, method selection, Xrefs, Live Tracer, Constant search, and Static fields
- Decompile a temporary fully remapped bytecode copy with CFR, Vineflower, or Procyon in a read-only source mode
- Resolve enabled class, package, method, and field aliases in Code Executor before target-side compilation
- Detect ambiguous custom aliases instead of compiling an unpredictable translation
- Save the workspace automatically to <code>~/.jpi/deobfuscation-workspace.json</code>
- Import and merge or replace JPI JSON workspaces
- Export JPI JSON, Tiny v2, TSRG2, and ProGuard mappings

Open <strong>Deobfuscation</strong>, enter a package prefix such as <code>a.b</code>, optionally enter excluded prefixes, and click <strong>Load scope</strong> to browse definitions without generating aliases. To map only the default package, select <strong>Default package only</strong>; the Scope and Exclude fields become inactive because every named package is omitted automatically. Edit the Mapped column directly, or select the desired kinds and click <strong>AutoMap</strong>. Package aliases are generated only when the Packages option is selected.

The mapping table supports simultaneous structured filters. For example, <code>class=abc field=a,b,c method=l,p,av1</code> shows the matching class together with only those fields and methods. Available keys are <code>class</code>, <code>field</code>, <code>method</code>, <code>package</code>, and <code>parameter</code>, including their plural forms. Values match original or mapped names, comma-separated values form an OR list, different keys are combined structurally, and <code>*</code> is available as a wildcard. Unqualified text remains an additional substring filter for descriptors, locations, tags, comments, and aliases.

The mapping layer never renames a loaded JVM definition and does not change target bytecode. In Loaded classes, choose <strong>Original, editable</strong> to decompile the active definition for source editing, or <strong>Mapped, read-only</strong> to decompile a temporary ASM-remapped copy for analysis. The mapped mode renames class references, packages, overloaded methods, fields, descriptors, signatures, and bytecode call sites before the selected decompiler runs. Apply source is disabled in this mode, while Raw bytecode continues to show the original active definition. Code Executor performs a lexical reverse translation immediately before sending source to the target. Text literals, character literals, and comments inside the submitted snippet are not rewritten. Parameter aliases are analysis metadata because an external executor snippet does not run inside the local-variable scope of the mapped target method.

JSON is the lossless workspace format and retains notes, tags, colors, disabled entries, parameters, and descriptors. Tiny v2, TSRG2, and ProGuard exports contain the compatible naming subset intended for other reverse-engineering tools.

</details>

<details>
<summary><strong>Heap / Object Inspector</strong></summary>

- Start from an explicit application class or package containing known static root fields
- Traverse a bounded identity graph without invoking application getters or <code>toString</code> methods
- Count unique reachable objects per runtime class and aggregate their shallow sizes from <code>Instrumentation.getObjectSize</code>
- Filter sample instances by class name, instance-field name, string value, primitive wrapper, number, boolean, character, or enum value
- Inspect bounded instance fields and array elements, then follow outgoing object references interactively
- Show the exact field and array path from every sample back to the selected known static root
- Keep only weak object handles so inspection does not prevent target objects from being collected
- Bound depth, visited objects, samples, root fields, array elements, value length, execution time, and retained handles
- Skip inaccessible module fields and avoid descending into JDK internals, classloaders, threads, and reflection metadata
- Export a complete live <code>.hprof</code> through the HotSpot diagnostic MXBean after an explicit pause and disk-space warning

Open <strong>Heap objects</strong> and enter a static root class such as <code>com.example.SessionRegistry</code> or a narrow package prefix. Optionally filter the reachable graph by instance class, field name, or scalar value. The Sample instances tab shows shallow size and the known-root path, Reachable class counts provides a bounded histogram, and Object details lets you follow outgoing references by double-clicking an object-valued field.

Live reachable instance counts cover objects found from the selected static roots within the configured limits. Their paths lead to known static roots selected for the live scan. Use <strong>Export full HPROF...</strong> for a full snapshot and open it in the <strong>HPROF / GC roots</strong> tab for offline analysis.

</details>

<details>
<summary><strong>Who references me? / Memory leak inspection</strong></summary>

- Open local HPROF files without an attached JVM
- Search snapshot instances by class-name fragment or enter a hexadecimal object ID
- Inspect incoming references, outgoing object fields, static references, and array items
- Follow any reference by double-clicking its row
- Find shortest representative paths to up to eight distinct GC roots with field names and root kinds
- Exclude weak, soft, and phantom referent edges from root-path searches by default
- Compute optional retained sizes and rank the 50 largest retained objects
- Run the Apache NetBeans heap analyzer in a separate JVM with a configurable memory limit
- Stop an analysis by closing the snapshot; the worker process releases mapped files on Windows

Open <strong>Heap objects -> HPROF / GC roots -> Open HPROF...</strong>. Enter a class fragment such as <code>UserSession</code>, click <strong>Find objects</strong>, then double-click an object or click <strong>Who references me?</strong>. The <strong>Paths to GC roots</strong> tab shows which fields keep the selected object reachable. Incoming and outgoing reference tabs let you navigate both directions. Enable <strong>Compute retained size</strong> before inspection or choose <strong>Largest retained objects</strong> to investigate possible memory leaks.

Retained size is the memory retained through an object under the analyzer's retention model. It is not the sum of all reachable objects, and retained sizes of different objects can overlap. A large retained size or a root path is evidence to investigate, not proof of a leak. Snapshot IDs are HPROF IDs, not live weak handles or <code>identityHashCode</code> values. For a remote target, copy the exported HPROF to the desktop before opening it.

Reference counts use the snapshot index; reference tables display at most 1,000 edges. Root-path traversal visits at most 50,000 objects with depth 128 and reports truncation. It returns one representative shortest path per discovered root, not every alternative path. Large dumps can require substantial disk space for <code>.nbcache</code> indexes beside the HPROF and several minutes of analysis. Increase <strong>Analyzer MiB</strong> before reopening a dump if its worker exhausts memory; the default limit is 2,048 MiB. Retained-size calculation uses the backend model independently of the root-path referent filter.

</details>

<details>
<summary><strong>ClassLoader Explorer</strong></summary>

- Build the actual parent hierarchy from defining classloaders and their parents, including Bootstrap
- Keep stable session loader IDs without holding strong references to the target loaders
- Browse every loaded definition through 500-row pages and a class-name filter
- Open the exact classloader-specific definition in Loaded classes by double-clicking a class row
- Show inherited URLClassLoader URLs and observed ProtectionDomain code-source locations
- Detect binary class names defined by multiple loaders and packages present in multiple namespaces
- Compare snapshots to keep weak-reference collection history, first-observed time, and last-observed time
- Jump to offline HPROF analysis for the selected loader type, then inspect its incoming references and retained size
- Browse loader-defined classes and their snapshot instance counts and shallow bytes in the HPROF panel
- Include the loader inventory in session ZIP exports as <code>classloaders.tsv</code>

Attach to a JVM and open <strong>ClassLoader Explorer</strong>. Select a loader in the tree to browse its defined classes and the <strong>Loader details / URLs</strong> tab. Use <strong>Duplicate definitions (global)</strong> to find multiple definitions such as <code>com.google.gson.Gson</code>; each row includes its loader and definition ID. Double-click the desired row to decompile that exact definition. <strong>Package collisions (global)</strong> shows package names present in more than one loader. These overlaps are common in plugin isolation and do not alone indicate a linkage error. The global tables display up to 2,000 duplicate-definition rows and 1,000 package rows; narrow the filter to inspect further matches.

Click <strong>Refresh loaders</strong> after plugins are loaded or unloaded. <code>collected</code> means the agent observed a cleared weak reference to a previously discovered loader. An active loader with zero current definitions is still alive. This history starts when Explorer first observes a loader; it does not reconstruct earlier unloads or exact JVM class-unload timestamps. Arrays are counted in each loader's inventory but excluded from duplicate-name and package-overlap analysis. The tree follows parent relationships and does not model custom child-first delegation rules or every loader instance that has never defined a class.

For leak investigation, select a loader and click <strong>Inspect retained memory...</strong>. Open a local HPROF and select the matching loader instance from the prefilled class search. Snapshot IDs differ from live session IDs and identity hashes; JPI does not claim to match them automatically. Inspect retained size and GC roots, then use <strong>Loader-defined classes</strong> to browse related classes and double-click one to find its snapshot instances. Counts and shallow bytes describe class association, not exclusive ownership of every object by that loader.

Loader URLs are best-effort metadata. Newer built-in loaders may not expose URLClassLoader APIs, so JPI uses observed class code sources. Custom <code>getURLs</code> overrides are skipped. Access denied by the target's security policy is reported rather than bypassed. The live shallow size of the loader object is distinct from retained memory, which requires offline HPROF analysis.

</details>

<details>
<summary><strong>Plugin API</strong></summary>

- Discover plugin entry points with Java <code>ServiceLoader</code> from <code>~/.jpi/plugins/*.jar</code>
- Load every plugin JAR through a dedicated classloader while sharing the stable JPI API from the application classloader
- Validate plugin IDs, extension IDs, API versions, duplicate registrations, hook definitions, and bounded target counts
- Give each plugin a persistent private data directory under <code>~/.jpi/plugin-data</code>
- Add Workspace or Advanced tabs dynamically and remove them safely during reload
- Add bytecode analyzers and deobfuscators to <strong>Loaded classes -> Plugin tools...</strong>
- Add decompilers directly to the existing decompiler selector
- Add exporters to <strong>Plugins -> Run exporter...</strong>
- Add declarative API hook profiles without copying plugin classes into the inspected JVM
- Notify plugins when a target session attaches or disconnects through a restricted <code>JpiSession</code> facade
- Roll back every registration, call plugin shutdown, and close JAR classloaders during reload or application shutdown
- Isolate discovery and initialization failures so one invalid JAR does not prevent JPI from starting

The smallest entry point is:

```java
public final class MyPlugin implements JpiPlugin {
    @Override public String name() {
        return "My Plugin";
    }

    @Override public void initialize(JpiContext context) {
        context.registerBytecodeAnalyzer(new MyAnalyzer());
    }
}
```

Add the implementation name to:

```text
META-INF/services/dev.whitedev.jpi.plugin.api.JpiPlugin
```

Build JPI with <code>mvn install</code>, declare <code>dev.whitedev:java-process-inspector:2.1.0</code> as a <code>provided</code> dependency in the plugin, then build the plugin for Java 21. Open <strong>Advanced -> Plugins</strong> to install its JAR, inspect registration failures, reload all plugin classloaders, run exporters, or open the plugin directory. A complete buildable project is available in <a href="examples/sample-plugin">examples/sample-plugin</a>.

Hook profiles contain only an ID, display metadata, and exact owner and method-name pairs. JPI serializes the selected definitions to the Java 8 agent, validates their size and count again inside the target, instruments matching application call sites with the existing bounded runtime, and restores modified classes normally when hooks stop. Plugin bytecode never needs to enter the target JVM.

Plugins are trusted local code, not a security sandbox. They execute with the same file, network, process, and JVM permissions as JPI. Install only JARs whose source and publisher you trust.

</details>

<details>
<summary><strong>Native symbols and debug metadata</strong></summary>

- Read PE exports, COFF symbol tables, and CodeView RSDS references to matching PDB files
- Read ELF <code>.symtab</code> and <code>.dynsym</code> symbols from 32-bit and 64-bit little-endian or big-endian images
- Decode DWARF 2, 3, and 4 <code>.debug_line</code> programs and collect source references from debug string sections
- Import Microsoft and GNU-style MAP symbols plus Microsoft MAP source-line records
- Extract decorated C++ names and source-file references embedded in PDB 7.0 containers
- Demangle common Itanium ABI and Microsoft C++ names while keeping every raw name visible
- Classify functions, data, line records, RTTI, vtables, vftables, and vbtables for focused filtering
- Merge several symbol sources, remove duplicate entries, and attach nearby line records to addressed symbols
- Detect adjacent <code>.pdb</code>, <code>.map</code>, <code>.debug</code>, and <code>&lt;binary&gt;.debug</code> files automatically
- Search by address, raw name, demangled name, source path, provider, or symbol kind and export the result to CSV
- Bound input files, section counts, symbol counts, line rows, strings, and merged results before allocating parser state

Open <strong>Native symbols</strong> under <strong>Advanced</strong>. Select an EXE, DLL, SYS, ELF, SO, PDB, MAP, or DEBUG file as the primary input. Add any separate symbol files in <strong>Additional sources</strong>, then click <strong>Analyze symbols</strong>. JPI also looks for matching symbol files next to the primary binary. Use the kind selector to isolate RTTI, virtual tables, source lines, functions, or data. Selecting a row shows its raw and demangled names, provider, address, size, and source location.

PDB support in this version intentionally performs safe container validation and bounded extraction of embedded decorated names and source references. It does not yet decode the complete DBI, TPI, IPI, and module streams. Exact PDB addresses, types, and line mappings therefore require a companion MAP or COFF source. DWARF line decoding currently covers versions 2 through 4 and uncompressed sections. DWARF 5 tables, split DWARF indexes, compressed <code>.zdebug_*</code> payloads, complete DIE type recovery, and vtable layout reconstruction remain future extensions. RTTI and vtable results currently come from ABI symbol classification rather than arbitrary memory scanning.

</details>

<details>
<summary><strong>Controlled modification tools</strong></summary>

- Java snippet execution without replacing global `System.out`
- Typed little-endian Windows memory search with chunk overlap and readable-page checks
- Address-based scan refinement and confirmed writes only to explicitly selected results
- Real `WriteProcessMemory` test against an allocated buffer in the test JVM
- DLL loading with minimal process rights, UTF-16 paths, timeout, and handle cleanup

</details>

---

## Architecture

```mermaid
flowchart LR
  subgraph controller [JPI desktop process]
    GUI[Unified Swing workspace]
    ATTACH[JVM discovery and Attach API]
    CLIENT[Versioned session client]
    WIN[Windows tools via JNA]
    SYMBOLS[Offline native symbol analysis]
    PLUGINS[Plugin manager and extension registry]
    DEBUGGER[Interactive debugger]
    PROFILER[JFR profiler and flame graphs]
  end
  subgraph target [Target JVM]
    AGENT[Embedded Instrumentation agent]
    INSPECT[Metrics, classes, fields, bytecode]
    TRACE[Bounded live method probes]
    FIELD[Bounded field write probes]
    FILEIO[Local file interception and rules]
    XREF[Static and observed Xrefs]
    MAP[Persistent deobfuscation overlay]
    EXEC[Isolated source executor]
    JDWP[JDI debug endpoint]
    JFR[JVM Flight Recorder]
  end
  GUI --> ATTACH
  GUI --> DEBUGGER
  GUI --> PROFILER
  DEBUGGER <-->|JDWP debug events and suspended state| JDWP
  ATTACH -->|load the same jpi.jar| AGENT
  GUI --> CLIENT
  CLIENT <-->|authenticated loopback or port-forwarded loopback| AGENT
  AGENT --> INSPECT
  AGENT --> TRACE
  AGENT --> FIELD
  AGENT --> FILEIO
  AGENT <-->|bounded JFR aggregates| JFR
  PROFILER --> CLIENT
  TRACE --> XREF
  INSPECT --> XREF
  XREF --> MAP
  MAP --> GUI
  MAP --> EXEC
  AGENT --> EXEC
  GUI --> WIN
  GUI --> SYMBOLS
  GUI --> PLUGINS
  PLUGINS -->|ServiceLoader| JARS[Trusted plugin JARs]
  SYMBOLS -->|PE, ELF, PDB, DWARF, MAP| FILES[Selected local files]
  WIN -->|explicit native operation| OS[Selected Windows process]
```

### Package map

| Package | Responsibility |
|---|---|
| `dev.whitedev.jpi.attach` | JVM discovery, agent loading, and session lifecycle |
| `dev.whitedev.jpi.debug` | JDI connectors, event loop, breakpoints, stepping, stacks, variables, evaluation, and lifecycle |
| `dev.whitedev.jpi.debug.watch` | Persistent watch expressions, typed comparisons, and object-specific field modification data breakpoints |
| `dev.whitedev.jpi.agent` | Agent entry point, control server, class registry, and target orchestration |
| `dev.whitedev.jpi.agent.analysis` | Constant-pool search, deobfuscation inventory, and Xref analysis |
| `dev.whitedev.jpi.agent.cfg` | Static control-flow analysis, bounded runtime block coverage, and ordered transitions |
| `dev.whitedev.jpi.analysis.difference` | Immutable run captures, CFG transition parsing, and behavioral comparison |
| `dev.whitedev.jpi.agent.field` | Exact PUTFIELD and PUTSTATIC instrumentation, bounded value transitions, stacks, and restoration |
| `dev.whitedev.jpi.provenance` | Value matching and runtime-to-static provenance correlation |
| `dev.whitedev.jpi.agent.file` | Java file call-site transformation, local rules, path redirection, bounded events, and restoration |
| `dev.whitedev.jpi.agent.heap` | Reachable-object inspection and optional heap dumps |
| `dev.whitedev.jpi.agent.loader` | Defining-loader inventory, parent hierarchy, URL metadata, and weak collection tracking |
| `dev.whitedev.jpi.loader` | Classloader snapshot parsing, duplicate definitions, and package-overlap analysis |
| `dev.whitedev.jpi.heap` | Offline HPROF reference indexes, GC-root paths, retained-size analysis, and isolated worker lifecycle |
| `dev.whitedev.jpi.agent.hook` | Automatic API hook profiles and call-site instrumentation |
| `dev.whitedev.jpi.agent.patch` | Runtime compilation, schema validation, method patching, and source execution |
| `dev.whitedev.jpi.agent.profiler` | Reflective JFR recording, event aggregation, safety bounds, and lifecycle |
| `dev.whitedev.jpi.agent.trace` | Method probes, conditions, events, exact runtime metrics, and dynamic call graphs |
| `dev.whitedev.jpi.profiler` | JFR status, category, report, flame, and ranking models |
| `dev.whitedev.jpi.protocol` | Binary protocol with stable operations and bounds |
| `dev.whitedev.jpi.nativeaccess` | Typed JNA boundary for process, memory, network, and DLL operations |
| `dev.whitedev.jpi.symbols` | Native symbol-source discovery, merging, C++ demangling, and report assembly |
| `dev.whitedev.jpi.symbols.model` | Immutable symbol, artifact, kind, and report models |
| `dev.whitedev.jpi.symbols.parse` | Bounded PE, COFF, ELF, DWARF, PDB, and MAP parsers |
| `dev.whitedev.jpi.plugin.api` | Versioned plugin lifecycle, context, registration, and target-session contracts |
| `dev.whitedev.jpi.plugin.api.*` | Typed tab, analyzer, decompiler, deobfuscator, exporter, and hook extensions |
| `dev.whitedev.jpi.plugin.runtime` | JAR discovery, classloader lifecycle, extension registry, and session facade |
| `dev.whitedev.jpi.decompile` | Embedded decompiler lifecycle and source extraction |
| dev.whitedev.jpi.deobfuscation | Persistent mapping model, inventory, and AutoMap |
| dev.whitedev.jpi.deobfuscation.bytecode | Read-only bytecode remapping for mapped decompilation |
| dev.whitedev.jpi.deobfuscation.io | JSON persistence and Tiny, TSRG, and ProGuard exports |
| dev.whitedev.jpi.deobfuscation.search | Structured multi-kind mapping queries |
| `dev.whitedev.jpi.ui` | Application shell, shared styling, editors, and asynchronous execution |
| `dev.whitedev.jpi.ui.connection` | Guided agent-server, SSH tunnel, and remote client setup |
| `dev.whitedev.jpi.ui.debug` | Interactive debugger controls, breakpoint management, frames, and lazy variable tree |
| `dev.whitedev.jpi.file` | File Monitor protocol models and codecs |
| `dev.whitedev.jpi.ui.file` | File events, filters, details, rules, redirection, and analysis navigation |
| `dev.whitedev.jpi.ui.profiler` | Recording controls, summaries, category rankings, and interactive flame graphs |
| `dev.whitedev.jpi.ui.browser` | Loaded-class navigation, decompilation, bytecode, and live editing |
| `dev.whitedev.jpi.ui.callgraph` | Runtime graph parsing, heat filtering, hierarchical layout, and weighted rendering |
| `dev.whitedev.jpi.ui.tracing` | Live tracer, automatic hooks, and Xref views |
| `dev.whitedev.jpi.ui.timeline` | Bounded multi-source runtime events, call-tree correlation, filtering, and unified timeline presentation |
| `dev.whitedev.jpi.ui.analysis` | Investigation sessions, interactive bytecode CFG, coverage, and two-run difference tracing |
| `dev.whitedev.jpi.ui.inspection` | Static fields, field-write provenance, constants, and heap-object views |
| `dev.whitedev.jpi.ui.heap` | Offline HPROF browsing and memory-leak investigation |
| `dev.whitedev.jpi.ui.loader` | ClassLoader Explorer tree, class pages, namespace comparisons, and memory navigation |
| `dev.whitedev.jpi.agent.exception` | Bounded live JFR exception aggregation and recording lifecycle |
| `dev.whitedev.jpi.exceptions` | Exception dashboard snapshots and protocol parsing |
| `dev.whitedev.jpi.ui.exceptions` | Live exception dashboard and analysis navigation |
| `dev.whitedev.jpi.ui.workspace` | Deobfuscation workspace and target-side code executor |
| `dev.whitedev.jpi.ui.system` | Runtime overview and environment snapshot views |
| `dev.whitedev.jpi.ui.nativeview` | Native symbols plus Windows network, memory, and DLL views |
| `dev.whitedev.jpi.ui.plugins` | Plugin installation, reload, diagnostics, and exporter UI |

## Protocol and security model

In the default attach mode, the controller binds an ephemeral loopback listener before loading the agent. Agent options contain the endpoint and a random one-use token, and the first agent message authenticates the session. In the opt-in tunneled mode, the direction is reversed: the agent binds a user-selected loopback port and authenticates the desktop client with the same one-use token. Both modes reject non-loopback bind and connection addresses. Every frame has a magic value, version, operation code, and bounded payload length. There is no wildcard bind, discovery file, default password, or unauthenticated remote service.

---

## Development

### Verification

```powershell
mvn test
mvn verify
java -jar target/jpi.jar
```

Integration tests cover late attach, an executable JAR launched with the early agent, and the reversed agent-server transport used through tunnels. The tunnel test authenticates a desktop client and dumps a real class from a child JVM. The early-agent test verifies that the application class is captured before `main()` and appears in the dynamic load timeline. A Windows-only test allocates a native buffer, writes through the production `WriteProcessMemory` path, and reads the replacement value back from the same address.

The late-attach integration test starts and aggregates a real JFR CPU and allocation recording, scans a known static heap root, inspects a sampled object through a weak handle, discovers and instruments a real static field write, verifies its before and after values, reads a scoped deobfuscation inventory, installs a Crypto API profile, captures a real MessageDigest call and restores its call-site class, installs a File Monitor redirect and block policy against real target calls, verifies emitted file events and exact class restoration, installs a live trace probe, captures a real invocation, verifies static and dynamic Xrefs plus method-level string search, restores the traced definition, compiles replacement Java source inside the running target, patches ordinary and lambda-based methods, reapplies raw class bytes, and verifies rollback after every mode. A separate debugger integration test launches a real suspended JVM, installs a pending method breakpoint before class preparation, steps by source line, reads and changes a local argument, evaluates an array item, changes breakpoint suspend policy, performs Force Early Return when supported, resumes every suspended thread, and verifies deterministic cleanup.

### Build output

| File | Purpose |
|---|---|
| `target/jpi.jar` | Controller + Java 8 agent + UI/runtime dependencies + embedded CFR, Vineflower, and Procyon resources |
| `target/surefire-reports/` | Unit-test reports |
| `target/failsafe-reports/` | End-to-end attach-test report |

### Release process

The release workflow runs on Windows with Java 21 when a semantic version tag is pushed. It rejects snapshot versions and tags that do not exactly match **pom.xml**, runs all unit and attach integration tests, validates the shaded JAR contents, creates a versioned JAR and SHA-256 file, builds a changelog from commits since the previous tag, and publishes a GitHub Release.

For JPI v2.2.0:

<pre><code>mvn clean verify
git add -A
git commit -m "Release JPI v2.2.0"
git push origin main
git tag -a v2.1.0 -m "JPI v2.2.0"
git push origin v2.2.0</code></pre>

A manual run of the Release workflow builds downloadable workflow artifacts without publishing a GitHub Release.

### Design rules

- Desktop code remains Java 21 bytecode compatible.
- Agent and protocol code remain Java 8 bytecode compatible.
- Protocol operations need a stable number and round-trip tests.
- UI work must not block the Swing event-dispatch thread.
- Native handles and temporary files need deterministic cleanup.
- Target reflection must not instantiate application classes.

## Limitations

- Attach can be disabled by JVM flags, container boundaries, OS policy, or a different user account.
- Interactive debugging requires a JVM launched by JPI's debugger or an existing JDWP endpoint. The Instrumentation agent cannot enable JDWP after JVM startup, and JPI does not attempt to bypass target security policy.
- Source-line stepping, local variable names, and source breakpoints depend on LineNumberTable and LocalVariableTable debug metadata. Method and bytecode-index breakpoints remain available without source symbols when the JVM exposes the requested location.
- Value editing follows JDI type compatibility. The MVP does not replace arbitrary object references, invoke methods during evaluation, add HotSwap schema changes, or replay side-effecting expressions.
- A JVM that already attempted to load an incompatible older JPI agent must be restarted before retrying with a rebuilt JAR.
- Early-agent mode requires control over the target launch command and is not a security-boundary bypass.
- Tunneled mode requires the same JPI build on the remote side, a reachable port-forwarding mechanism, and permission to attach to or start the target JVM. The listener accepts one authenticated session and closes when its timeout expires or the session ends.
- JFR profiling requires a target JVM that provides <code>jdk.jfr</code> and <code>jdk.jfr.consumer</code>, normally Java 11 or newer. Results are sampled or event-based estimates, not exact per-method accounting, and enabling high-volume exception or allocation categories can add target overhead.
- The executor requires `JavaCompiler` in the target and compiles against its visible compiler class path.
- Hidden classes are listed when the JVM exposes them, definitions that never pass through Java Instrumentation may remain unavailable.
- Runtime source editing uses the target JDK compiler when present and an embedded Java 8-compatible ECJ fallback otherwise. JPI exposes loaded class definitions and bundled javax.annotation types to the compiler, but invalid source emitted by a decompiler can still require manual correction or a different decompiler.
- Standard HotSwap changes method bodies only and does not add fields, methods, interfaces, superclasses, or generated nested classes.
- Existing lambdas can be edited with the Java compiler backend when their synthetic method count and captured-variable shape remain compatible. Adding more lambda bodies or changing their capture signature would add or change methods and is rejected by standard HotSwap.
- Constructors, class initializers, abstract methods, and native methods are not available in method-only mode or Live Tracer.
- Live Tracer currently targets modifiable non-bootstrap classes whose classloader can resolve the JPI trace runtime.
- Call graph timing adds a lightweight token and monotonic clock read to every invocation of a traced method. Argument rendering, stack capture, conditions, and Time Tunnel storage remain governed by the selected probe limits. Timing is inclusive, and callers outside instrumented methods can be incomplete when their stack samples were dropped.
- Runtime Timeline gives exact call-tree correlation for trace events and bounded heuristic correlation for other sources. Matching by thread and time or time alone does not prove that one event caused another.
- Difference tracing compares only events captured by active probes and profiles during each recording. Ordered branch comparison covers one explicitly selected method, is capped at 20,000 transitions per run, and can perturb timing in very hot methods.
- Field-write tracing observes direct bytecode PUTFIELD and PUTSTATIC instructions in available loaded classes. Writes performed entirely by native code, Unsafe, VarHandle internals, reflection internals, hidden definitions, or classes loaded after the scan are not captured by that probe.
- Live Heap / Object Inspector counts and paths cover the bounded graph reachable from selected static roots. Offline HPROF analysis indexes the snapshot and separately limits displayed references and root-path searches. Reflective live access can be denied by modules, and weak sample handles can expire. Full HPROF export is HotSpot-specific and can pause the target or consume substantial disk space.
- Automatic API Hooks observe direct bytecode call sites available in loaded non-bootstrap classes. Calls made entirely inside JDK internals, native code, unavailable definitions, or classes loaded after a profile starts are not included in that run. Restart the selected profiles to scan newly loaded classes.
- File Monitor observes covered Java call sites in available loaded application classes. Native file access, JNI, unavailable definitions, and classes loaded after the scan are not captured until the monitor is restarted. Events are emitted before the underlying call, so successful completion and exact read results are not claimed.
- Dynamic Xrefs cover traced methods and aggregate observed call sites for the active session. Static reverse scans are bounded and can omit definitions whose bytecode is unavailable.
- Trace value is runtime provenance evidence, not a complete JVM taint proof. It can only connect values captured by active field-write or Live Tracer probes, and static Xrefs show potential users rather than confirmed runtime propagation.
- Deobfuscation mappings are a controller-side overlay keyed by JVM names and descriptors. Mapped decompilation is read-only and never redefines the target, local variables are not reconstructed, and duplicate binary names from different classloaders currently share one exported name.
- Raw `.class` replacements must preserve the exact class name and HotSwap-compatible schema.
- Strong module boundaries can prevent reading selected fields, those fields are skipped.
- Memory scanning and DLL injection are Windows-only and may require elevated rights.
- A DLL must match the target process architecture.
- PDB analysis currently extracts embedded decorated names and source references but does not decode complete Microsoft DBI, TPI, IPI, module, type, address, and line streams. Supply a matching MAP file or PE/COFF symbols for addresses.
- DWARF line decoding currently supports versions 2 through 4 in uncompressed ELF sections. DWARF 5, split DWARF, compressed debug sections, complete type DIEs, and reconstructed vtable layouts are not decoded yet.
- Plugins are trusted local code and are not sandboxed. Reload removes registered extensions and closes their classloaders, but a malicious or defective plugin can retain threads, native resources, or global state outside JPI's lifecycle controls.

## Third-party components

Embedded decompiler versions, licenses, source projects, and verified artifact hashes are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Authors

- [@0WhiteDev](https://github.com/0WhiteDev)
- [@DevsMarket](https://github.com/DEVS-MARKET)

## License

Java Process Inspector is available under the [MIT License](LICENSE).

---
