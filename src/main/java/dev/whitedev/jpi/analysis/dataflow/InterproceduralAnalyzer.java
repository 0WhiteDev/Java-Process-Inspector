package dev.whitedev.jpi.analysis.dataflow;

import dev.whitedev.jpi.cases.InvestigationCase;
import org.objectweb.asm.ClassReader;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class InterproceduralAnalyzer {
    private static final int MAX_DEPTH = 3;
    private static final int MAX_EXPANSIONS = 8;
    private static final int MAX_SITES = 4_000;
    private final long deadline = System.nanoTime() + 2_000_000_000L;
    private final List<DefUseGraph.Site> sites = new ArrayList<>();
    private final List<List<Integer>> inputs = new ArrayList<>();
    private final List<List<Integer>> users = new ArrayList<>();
    private final List<List<Integer>> conditions = new ArrayList<>();
    private final List<List<Integer>> memory = new ArrayList<>();
    private final List<List<Integer>> exceptional = new ArrayList<>();
    private final Map<Integer, List<DefUseGraph.CallInput>> operands = new HashMap<>();
    private final Map<Integer, DefUseGraph.Call> calls = new LinkedHashMap<>();
    private final List<String> boundaries = new ArrayList<>();
    private final Map<Key, DefUseGraph> parsed = new HashMap<>();
    private final Set<Key> path = new HashSet<>();
    private final Map<String, List<Definition>> candidates;
    private int expansions;
    private boolean partial;

    private InterproceduralAnalyzer(Map<String, List<Definition>> candidates) {
        this.candidates = candidates;
    }

    public static DefUseGraph live(byte[] bytes, String id, String method, String descriptor) throws IOException {
        DefUseGraph root = BytecodeDataFlowAnalyzer.analyze(bytes, method, descriptor);
        Definition target = new Definition(id, new ClassReader(bytes).getClassName(), bytes);
        return new InterproceduralAnalyzer(Map.of()).run(target, method, descriptor, root);
    }

    public static DefUseGraph offline(InvestigationCase data, InvestigationCase.Definition selected,
                                      String method, String descriptor) throws IOException {
        byte[] bytes = data.bytecode().get(selected.id());
        DefUseGraph root = BytecodeDataFlowAnalyzer.analyze(bytes, method, descriptor);
        Definition target = new Definition(selected.id(), selected.name().replace('.', '/'), bytes);
        Map<String, List<Definition>> candidates = new HashMap<>();
        for (var item : data.catalog()) {
            if (selected.loader().isBlank() || !item.loader().equals(selected.loader())) continue;
            String owner = item.name().replace('.', '/');
            candidates.computeIfAbsent(owner, key -> new ArrayList<>())
                    .add(new Definition(item.id(), owner, data.bytecode().get(item.id())));
        }
        return new InterproceduralAnalyzer(candidates).run(target, method, descriptor, root);
    }

    private DefUseGraph run(Definition target, String method, String descriptor, DefUseGraph root) {
        append(target, new Key(target.id(), method, descriptor), root, 0);
        return new DefUseGraph(sites, inputs, users, conditions, operands, partial,
                new DefUseGraph.Details(memory, exceptional, calls, root.details().parameters(),
                        root.details().returns(), boundaries));
    }

    private int append(Definition definition, Key key, DefUseGraph graph, int depth) {
        int base = sites.size();
        path.add(key);
        parsed.put(key, graph);
        partial |= graph.partial();
        String context = depth == 0 ? "" : definition.owner() + "." + key.method() + key.descriptor() + " | " + definition.id();
        if (context.length() > 200) context = context.substring(0, 197) + "...";
        for (int i = 0; i < graph.sites().size(); i++) {
            DefUseGraph.Site site = graph.sites().get(i);
            String name = depth == 0 ? site.label() : "[" + context + "] " + site.label();
            sites.add(new DefUseGraph.Site(name, site.reachable()));
            inputs.add(shift(graph.inputs().get(i), base));
            users.add(shift(graph.users().get(i), base));
            conditions.add(shift(graph.conditions().get(i), base));
            memory.add(shift(graph.details().memory().get(i), base));
            exceptional.add(shift(graph.details().exceptional().get(i), base));
        }
        graph.callInputs().forEach((index, arguments) -> operands.put(base + index,
                arguments.stream().map(argument -> new DefUseGraph.CallInput(argument.label(), shift(argument.origins(), base))).toList()));
        graph.details().calls().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
            int site = base + entry.getKey();
            calls.put(site, entry.getValue());
            expand(definition, site, entry.getValue(), depth);
        });
        path.remove(key);
        return base;
    }

    private void expand(Definition caller, int site, DefUseGraph.Call call, int depth) {
        if (!call.direct() || "<init>".equals(call.name())) {
            boundary(site, "Virtual, dynamic or constructor dispatch is not expanded");
            return;
        }
        Definition target = caller.owner().equals(call.owner()) ? caller : null;
        if (target == null) {
            List<Definition> definitions = candidates.getOrDefault(call.owner(), List.of());
            if (definitions.size() == 1) target = definitions.getFirst();
        }
        if (target == null || target.bytes() == null) {
            boundary(site, "No unique eligible definition with available bytecode");
            return;
        }
        Key key = new Key(target.id(), call.name(), call.descriptor());
        if (depth >= MAX_DEPTH || expansions >= MAX_EXPANSIONS || path.contains(key)
                || System.nanoTime() >= deadline || Thread.currentThread().isInterrupted()) {
            boundary(site, "Recursion or expansion budget reached");
            return;
        }
        try {
            DefUseGraph callee = parsed.get(key);
            if (callee == null)
                callee = BytecodeDataFlowAnalyzer.analyze(target.bytes(), call.name(), call.descriptor(), deadline);
            if (sites.size() + callee.sites().size() > MAX_SITES) {
                boundary(site, "Expanded graph exceeds its site budget");
                return;
            }
            expansions++;
            int start = append(target, key, callee, depth + 1);
            List<DefUseGraph.CallInput> args = operands.getOrDefault(site, List.of());
            for (int i = 0; i < Math.min(args.size(), callee.details().parameters().size()); i++) {
                for (int origin : args.get(i).origins()) connect(origin, start + callee.details().parameters().get(i));
            }
            for (int returned : callee.details().returns()) connect(start + returned, site);
            if (!caller.id().equals(target.id()))
                boundary(site, "Expanded a same-loader archive candidate; runtime resolution is not proven");
        } catch (IOException error) {
            boundary(site, "The selected target method could not be analyzed");
        }
    }

    private void connect(int from, int to) {
        if (!inputs.get(to).contains(from)) inputs.get(to).add(from);
        if (!users.get(from).contains(to)) users.get(from).add(to);
    }

    private void boundary(int site, String reason) {
        partial = true;
        if (boundaries.size() < 100) boundaries.add("v" + site + ": " + reason);
    }

    private static List<Integer> shift(List<Integer> values, int base) {
        List<Integer> result = new ArrayList<>(values.size());
        for (int value : values) result.add(base + value);
        return result;
    }

    private record Definition(String id, String owner, byte[] bytes) {
    }

    private record Key(String id, String method, String descriptor) {
    }
}
