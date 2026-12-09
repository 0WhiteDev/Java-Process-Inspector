package dev.whitedev.jpi.analysis.dataflow;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.List;
import java.util.Map;

final class ControlDependencies {
    private ControlDependencies() {
    }

    static BitSet[] rows(int count, int width) {
        BitSet[] rows = new BitSet[count];
        for (int i = 0; i < count; i++) rows[i] = new BitSet(width);
        return rows;
    }

    static void exceptional(MethodNode method, Map<AbstractInsnNode, Integer> sites, BitSet[] normal,
                            BitSet[] transfers, List<List<Integer>> dependencies, Runnable budget) {
        BitSet ordinary = reachable(0, normal);
        BitSet[] protectedBy = rows(normal.length, normal.length);
        for (int from = 0; from < transfers.length; from++) {
            for (int to = transfers[from].nextSetBit(0); to >= 0; to = transfers[from].nextSetBit(to + 1))
                protectedBy[to].set(from);
        }
        for (int handler = 0; handler < normal.length; handler++) {
            if (protectedBy[handler].isEmpty()) continue;
            budget.run();
            BitSet region = reachable(handler, normal);
            region.andNot(ordinary);
            region.set(handler);
            for (int i = region.nextSetBit(0); i >= 0; i = region.nextSetBit(i + 1)) {
                Integer destination = sites.get(method.instructions.get(i));
                if (destination == null) continue;
                for (int from = protectedBy[handler].nextSetBit(0); from >= 0; from = protectedBy[handler].nextSetBit(from + 1)) {
                    Integer source = sites.get(method.instructions.get(from));
                    if (source != null) dependencies.get(destination).add(source);
                }
            }
        }
    }

    private static BitSet reachable(int start, BitSet[] edges) {
        BitSet seen = new BitSet(edges.length);
        ArrayDeque<Integer> pending = new ArrayDeque<>();
        seen.set(start);
        pending.add(start);
        while (!pending.isEmpty()) {
            BitSet next = (BitSet) edges[pending.removeFirst()].clone();
            next.andNot(seen);
            for (int i = next.nextSetBit(0); i >= 0; i = next.nextSetBit(i + 1)) pending.addLast(i);
            seen.or(next);
        }
        return seen;
    }

    static boolean fill(MethodNode method, Map<AbstractInsnNode, Integer> sites, BitSet[] normal,
                        List<List<Integer>> conditions, Runnable budget) {
        int exit = normal.length;
        BitSet[] predecessors = rows(exit, exit);
        BitSet canExit = new BitSet(exit);
        ArrayDeque<Integer> pending = new ArrayDeque<>();
        for (int i = 0; i < exit; i++) {
            if (normal[i].isEmpty()) {
                canExit.set(i);
                pending.addLast(i);
            }
            for (int to = normal[i].nextSetBit(0); to >= 0; to = normal[i].nextSetBit(to + 1))
                predecessors[to].set(i);
        }
        while (!pending.isEmpty()) {
            BitSet incoming = predecessors[pending.removeFirst()];
            for (int from = incoming.nextSetBit(0); from >= 0; from = incoming.nextSetBit(from + 1)) {
                if (!canExit.get(from)) {
                    canExit.set(from);
                    pending.addLast(from);
                }
            }
        }
        BitSet[] postdom = rows(exit + 1, exit + 1);
        postdom[exit].set(exit);
        for (int i = 0; i < exit; i++) postdom[i].set(0, exit + 1);
        boolean changed;
        do {
            changed = false;
            for (int i = exit - 1; i >= 0; i--) {
                budget.run();
                BitSet next = new BitSet(exit + 1);
                if (normal[i].isEmpty() || !canExit.get(i)) {
                    next.set(exit);
                } else {
                    next.set(0, exit + 1);
                    for (int to = normal[i].nextSetBit(0); to >= 0; to = normal[i].nextSetBit(to + 1))
                        next.and(postdom[to]);
                }
                next.set(i);
                if (!next.equals(postdom[i])) {
                    postdom[i] = next;
                    changed = true;
                }
            }
        } while (changed);
        for (int from = 0; from < exit; from++) {
            budget.run();
            if (!canExit.get(from) || normal[from].cardinality() < 2) continue;
            Integer branch = sites.get(method.instructions.get(from));
            if (branch == null) continue;
            BitSet dependent = new BitSet(exit + 1);
            for (int to = normal[from].nextSetBit(0); to >= 0; to = normal[from].nextSetBit(to + 1))
                dependent.or(postdom[to]);
            dependent.andNot(postdom[from]);
            for (int i = dependent.nextSetBit(0); i >= 0 && i < exit; i = dependent.nextSetBit(i + 1)) {
                Integer site = sites.get(method.instructions.get(i));
                if (site != null) conditions.get(site).add(branch);
            }
        }
        return canExit.cardinality() < exit;
    }
}
