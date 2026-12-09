package dev.whitedev.jpi.analysis.dataflow;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record DefUseGraph(List<Site> sites, List<List<Integer>> inputs, List<List<Integer>> users,
                          List<List<Integer>> conditions, Map<Integer, List<CallInput>> callInputs, boolean partial,
                          Details details) {
    public DefUseGraph {
        sites = List.copyOf(sites);
        inputs = freeze(inputs);
        users = freeze(users);
        conditions = freeze(conditions);
        callInputs = Map.copyOf(callInputs);
    }

    public List<Integer> backward(int selected) {
        return slice(selected, inputs);
    }

    public List<Integer> forward(int selected) {
        return slice(selected, users);
    }

    public List<Integer> backward(CallInput input) {
        return walk(input.origins(), inputs);
    }

    static List<List<Integer>> freeze(List<List<Integer>> links) {
        return links.stream().map(List::copyOf).toList();
    }

    private static List<Integer> slice(int root, List<List<Integer>> links) {
        var result = new LinkedHashSet<>(walk(List.of(root), links));
        result.remove(root);
        return List.copyOf(result);
    }

    private static List<Integer> walk(List<Integer> roots, List<List<Integer>> links) {
        Set<Integer> visited = new LinkedHashSet<>(roots);
        ArrayDeque<Integer> pending = new ArrayDeque<>(roots);
        while (!pending.isEmpty()) {
            for (int next : links.get(pending.removeFirst())) {
                if (visited.add(next)) pending.addLast(next);
            }
        }
        return List.copyOf(visited);
    }

    public record CallInput(String label, List<Integer> origins) {
        public CallInput {
            origins = List.copyOf(origins);
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public record Site(String label, boolean reachable) {
        @Override
        public String toString() {
            return reachable ? label : label + " [unreachable]";
        }
    }

    public record Call(String owner, String name, String descriptor, boolean direct) {
    }

    public record Details(List<List<Integer>> memory, List<List<Integer>> exceptional, Map<Integer, Call> calls,
                          List<Integer> parameters, List<Integer> returns, List<String> boundaries) {
        public Details {
            memory = freeze(memory);
            exceptional = freeze(exceptional);
            calls = Map.copyOf(calls);
            parameters = List.copyOf(parameters);
            returns = List.copyOf(returns);
            boundaries = List.copyOf(boundaries);
        }
    }
}
