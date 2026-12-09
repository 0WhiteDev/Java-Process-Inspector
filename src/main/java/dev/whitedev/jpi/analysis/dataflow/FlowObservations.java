package dev.whitedev.jpi.analysis.dataflow;

import dev.whitedev.jpi.cases.InvestigationCase;
import dev.whitedev.jpi.ui.timeline.TimelineEvent;
import dev.whitedev.jpi.ui.timeline.TimelineSource;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public record FlowObservations(int matchedCalls, List<String> callIds) {
    public static final FlowObservations NONE = new FlowObservations(0, List.of());

    public FlowObservations {
        callIds = List.copyOf(callIds);
    }

    public static FlowObservations read(String id, String method, String descriptor,
                                        List<TimelineEvent> events, List<InvestigationCase.Trace> traces) {
        if (id.isEmpty()) return NONE;
        Set<String> calls = new LinkedHashSet<>();
        for (var trace : traces) {
            if (trace.classId().equals(id) && trace.method().equals(method) && trace.descriptor().equals(descriptor))
                calls.add(Long.toString(trace.sequence()));
        }
        for (var event : events) {
            var symbol = event.symbol();
            if (event.source() == TimelineSource.TRACE && symbol != null && symbol.definitionId().equals(id)
                    && symbol.member().equals(method) && symbol.descriptor().equals(descriptor) && !event.callId().isEmpty())
                calls.add(event.callId());
        }
        return new FlowObservations(calls.size(), calls.stream().limit(40).toList());
    }

    public String summary() {
        return matchedCalls == 0 ? "No recorded calls matched this exact definition and method."
                : matchedCalls + " recorded calls for this exact method. These do not confirm individual static edges.";
    }
}
