package dev.whitedev.jpi.analysis.dataflow;

import dev.whitedev.jpi.cases.InvestigationCase;
import dev.whitedev.jpi.ui.timeline.TimelineEvent;

import java.io.IOException;
import java.util.List;

public record FlowResult(DefUseGraph graph, FlowObservations observations) {
    public static FlowResult live(byte[] bytes, String id, String method, String descriptor,
                                  List<TimelineEvent> events) throws IOException {
        return new FlowResult(InterproceduralAnalyzer.live(bytes, id, method, descriptor),
                FlowObservations.read(id, method, descriptor, events, List.of()));
    }

    public static FlowResult offline(InvestigationCase data, InvestigationCase.Definition definition, String method,
                                     String descriptor) throws IOException {
        return new FlowResult(InterproceduralAnalyzer.offline(data, definition, method, descriptor),
                FlowObservations.read(definition.id(), method, descriptor, data.timeline(), data.traces()));
    }

    public String summary() {
        StringBuilder text = new StringBuilder("Possible static dependencies. Not confirmed by runtime.\n");
        text.append(graph.partial() ? "Partial graph" : "Graph").append(": ").append(graph.sites().size()).append(" sites.\n");
        text.append(observations.summary()).append("\n\n");
        for (int i = 0; i < graph.sites().size(); i++) {
            if (text.length() > 9000) {
                text.append("Additional sites omitted. Reopen Data Flow for the complete available graph.\n");
                break;
            }
            text.append("v").append(i).append(" ").append(graph.sites().get(i)).append('\n');
            append(text, "Inputs", graph.inputs().get(i));
            append(text, "Memory writes", graph.details().memory().get(i));
            append(text, "Conditions", graph.conditions().get(i));
            append(text, "Possible exception transfers", graph.details().exceptional().get(i));
        }
        return text.toString();
    }

    private static void append(StringBuilder text, String label, List<Integer> sites) {
        if (sites.isEmpty()) return;
        text.append("  ").append(label).append(": ");
        int size = Math.min(20, sites.size());
        for (int i = 0; i < size; i++) {
            if (i > 0) text.append(", ");
            text.append("v").append(sites.get(i));
        }
        if (size < sites.size()) text.append(", ...");
        text.append('\n');
    }
}
