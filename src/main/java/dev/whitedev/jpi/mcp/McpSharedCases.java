package dev.whitedev.jpi.mcp;

import com.google.gson.JsonObject;
import dev.whitedev.jpi.cases.CaseArchive;
import dev.whitedev.jpi.evidence.EvidenceGraphBuilder;
import dev.whitedev.jpi.evidence.EvidenceStore.Graph;
import dev.whitedev.jpi.evidence.EvidenceStore.Kind;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class McpSharedCases {
    private volatile List<SharedCase> shared = List.of();

    public static List<SharedCase> load(List<Path> paths) throws IOException {
        if (paths.isEmpty() || paths.size() > 2) throw new IOException("Select one or two case files.");
        List<SharedCase> result = new ArrayList<>();
        for (Path path : paths) {
            var data = CaseArchive.open(path);
            Graph graph = data.evidenceGraph() == null ? EvidenceGraphBuilder.saved(data) : data.evidenceGraph();
            var dataFlow = data.evidence().stream().filter(item -> item.kind().equals("Data Flow")).limit(16)
                    .map(item -> new DataFlowReport(McpJson.bounded(item.title(), 300), item.classId(), item.method(),
                            item.descriptor(), McpJson.bounded(item.text(), 12_000))).toList();
            result.add(new SharedCase(McpJson.bounded(data.manifest().title(), 200),
                    data.manifest().startedAt(), data.manifest().endedAt(), data.catalog().size(),
                    data.timeline().size(), data.traces().size(), graph, dataFlow));
        }
        return List.copyOf(result);
    }

    public List<SharedCase> snapshot() {
        return shared;
    }

    public void replace(List<SharedCase> cases) {
        shared = List.copyOf(cases);
    }

    void verify(List<SharedCase> expected) {
        if (shared != expected) throw new McpException(McpErrorCode.SESSION_CHANGED,
                "The cases shared in JPI changed. List the shared cases again.");
    }

    public static Map<String, Object> read(String tool, JsonObject args, List<SharedCase> cases) {
        return switch (tool) {
            case "jpi_list_shared_cases" -> {
                List<Map<String, Object>> results = new ArrayList<>();
                for (int index = 0; index < cases.size(); index++) results.add(summary(cases.get(index), index + 1));
                yield Map.of("results", results);
            }
            case "jpi_get_case_evidence" -> {
                int slot = number(args, "case", 0, 1, cases.size());
                int offset = number(args, "offset", 0, 0, 8000);
                int limit = number(args, "limit", 25, 1, 50);
                String section = args.has("section") && args.get("section").isJsonPrimitive()
                        && args.get("section").getAsJsonPrimitive().isString() ? args.get("section").getAsString() : "";
                Graph graph = cases.get(slot - 1).graph();
                yield switch (section) {
                    case "nodes" -> page(graph.nodes(), offset, limit, graph.partial());
                    case "edges" -> page(graph.edges(), offset, limit, graph.partial());
                    case "dataflow" -> page(cases.get(slot - 1).dataFlow(), offset, limit, graph.partial());
                    default -> throw invalid("section must be nodes, edges or dataflow.");
                };
            }
            case "jpi_compare_shared_cases" -> {
                if (cases.size() != 2) throw invalid("Share two cases in the JPI window before comparing.");
                SharedCase baseline = cases.getFirst();
                SharedCase comparison = cases.getLast();
                Map<Kind, Integer> delta = new EnumMap<>(Kind.class);
                var first = edgeCounts(baseline);
                var second = edgeCounts(comparison);
                for (Kind kind : Kind.values()) delta.put(kind, second.get(kind) - first.get(kind));
                yield Map.of("baseline", summary(baseline, 1), "comparison", summary(comparison, 2),
                        "delta", Map.of("definitions", comparison.definitions() - baseline.definitions(),
                                "timelineEvents", comparison.timelineEvents() - baseline.timelineEvents(),
                                "traces", comparison.traces() - baseline.traces(), "edgeCounts", delta),
                        "note", "Snapshot totals only. Counts depend on capture coverage. IDs are case-local; no invocation matching is implied.");
            }
            default -> throw invalid("Unknown case tool.");
        };
    }

    private static Map<String, Object> page(List<?> rows, int offset, int limit, boolean partial) {
        int start = Math.min(offset, rows.size());
        int end = Math.min(start + limit, rows.size());
        return Map.of("results", rows.subList(start, end), "offset", start, "nextOffset", end,
                "hasMore", end < rows.size(), "partial", partial);
    }

    private static Map<String, Object> summary(SharedCase value, int slot) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("case", slot);
        result.put("title", value.title());
        result.put("startedAt", value.startedAt());
        result.put("endedAt", value.endedAt());
        result.put("definitions", value.definitions());
        result.put("timelineEvents", value.timelineEvents());
        result.put("traces", value.traces());
        result.put("nodes", value.graph().nodes().size());
        result.put("edgeCounts", edgeCounts(value));
        result.put("partial", value.graph().partial());
        result.put("dataFlowReports", value.dataFlow().size());
        return result;
    }

    private static Map<Kind, Integer> edgeCounts(SharedCase value) {
        Map<Kind, Integer> kinds = new EnumMap<>(Kind.class);
        for (Kind kind : Kind.values()) kinds.put(kind, 0);
        for (var edge : value.graph().edges()) kinds.merge(edge.kind(), 1, Integer::sum);
        return kinds;
    }

    private static int number(JsonObject args, String name, int fallback, int min, int max) {
        try {
            if (!args.has(name)) {
                if (fallback >= min && fallback <= max) return fallback;
                throw new IllegalArgumentException();
            }
            var input = args.get(name);
            if (!input.isJsonPrimitive() || !input.getAsJsonPrimitive().isNumber())
                throw new IllegalArgumentException();
            int value = input.getAsBigDecimal().intValueExact();
            if (value >= min && value <= max) return value;
        } catch (RuntimeException ignored) {
        }
        throw invalid("Invalid " + name + ". Check the list of shared cases and the requested page.");
    }

    private static McpException invalid(String message) {
        return new McpException(McpErrorCode.INVALID_ARGUMENT, message);
    }

    public record SharedCase(String title, long startedAt, long endedAt, int definitions, int timelineEvents,
                             int traces, Graph graph, List<DataFlowReport> dataFlow) {
        public SharedCase {
            dataFlow = List.copyOf(dataFlow);
        }
    }

    public record DataFlowReport(String title, String definitionId, String method, String descriptor, String text) {
    }
}
