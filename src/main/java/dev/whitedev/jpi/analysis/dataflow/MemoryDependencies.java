package dev.whitedev.jpi.analysis.dataflow;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class MemoryDependencies {
    private MemoryDependencies() {
    }

    static void link(MethodNode method, Map<AbstractInsnNode, Integer> sites, BitSet[] normal, BitSet[] exceptions,
                     List<List<Integer>> memory, List<List<Integer>> values, List<List<List<Integer>>> operands,
                     List<AbstractInsnNode> instructions, Runnable budget) {
        BitSet[] incoming = ControlDependencies.rows(normal.length, normal.length);
        for (int i = 0; i < normal.length; i++) {
            BitSet outgoing = (BitSet) normal[i].clone();
            outgoing.or(exceptions[i]);
            for (int to = outgoing.nextSetBit(0); to >= 0; to = outgoing.nextSetBit(to + 1)) incoming[to].set(i);
        }
        for (int i = 0; i < normal.length; i++) {
            AbstractInsnNode read = method.instructions.get(i);
            int opcode = read.getOpcode();
            if (opcode != Opcodes.GETFIELD && opcode != Opcodes.GETSTATIC && !arrayRead(opcode)) continue;
            int reader = sites.get(read);
            if (incoming[i].isEmpty()) continue;
            BitSet visited = new BitSet(normal.length);
            ArrayDeque<Integer> pending = new ArrayDeque<>();
            pending.add(i);
            visited.set(i);
            while (!pending.isEmpty()) {
                budget.run();
                BitSet predecessors = incoming[pending.removeFirst()];
                for (int j = predecessors.nextSetBit(0); j >= 0; j = predecessors.nextSetBit(j + 1)) {
                    if (visited.get(j)) continue;
                    visited.set(j);
                    pending.addLast(j);
                    AbstractInsnNode write = method.instructions.get(j);
                    if (!compatible(read, write)) continue;
                    int writer = sites.get(write);
                    if (opcode != Opcodes.GETSTATIC && disjoint(reader, writer, operands, values, instructions, false))
                        continue;
                    if (arrayRead(opcode) && disjoint(reader, writer, operands, values, instructions, true)) continue;
                    memory.get(reader).add(writer);
                }
            }
        }
    }

    private static boolean compatible(AbstractInsnNode read, AbstractInsnNode write) {
        if (read instanceof FieldInsnNode field && write instanceof FieldInsnNode store) {
            return (field.getOpcode() == Opcodes.GETSTATIC ? store.getOpcode() == Opcodes.PUTSTATIC
                    : store.getOpcode() == Opcodes.PUTFIELD)
                    && field.name.equals(store.name) && field.desc.equals(store.desc);
        }
        return arrayRead(read.getOpcode()) && write.getOpcode() == read.getOpcode() + Opcodes.IASTORE - Opcodes.IALOAD;
    }

    private static boolean disjoint(int read, int write, List<List<List<Integer>>> operands,
                                    List<List<Integer>> values, List<AbstractInsnNode> instructions, boolean index) {
        Object left = known(read, index ? 1 : 0, operands, values, instructions, index);
        Object right = known(write, index ? 1 : 0, operands, values, instructions, index);
        return left != null && right != null && !Objects.equals(left, right);
    }

    private static Object known(int site, int position, List<List<List<Integer>>> operands, List<List<Integer>> values,
                                List<AbstractInsnNode> instructions, boolean index) {
        List<List<Integer>> groups = operands.get(site);
        if (position >= groups.size()) return null;
        List<Integer> sources = groups.get(position);
        for (int depth = 0; depth < 24 && sources.size() == 1; depth++) {
            int source = sources.getFirst();
            AbstractInsnNode instruction = instructions.get(source);
            if (instruction == null) return null;
            int op = instruction.getOpcode();
            if (index && op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) return op - Opcodes.ICONST_0;
            if (index && (op == Opcodes.BIPUSH || op == Opcodes.SIPUSH)) return ((IntInsnNode) instruction).operand;
            if (index && instruction instanceof LdcInsnNode ldc && ldc.cst instanceof Integer value) return value;
            if (!index && (op == Opcodes.NEW || op == Opcodes.NEWARRAY || op == Opcodes.ANEWARRAY
                    || op == Opcodes.MULTIANEWARRAY)) return source;
            if (index ? op != Opcodes.ILOAD && op != Opcodes.ISTORE
                    : op != Opcodes.ALOAD && op != Opcodes.ASTORE && op != Opcodes.CHECKCAST && op != Opcodes.DUP)
                return null;
            sources = values.get(source);
        }
        return null;
    }

    static boolean arrayRead(int opcode) {
        return opcode >= Opcodes.IALOAD && opcode <= Opcodes.SALOAD;
    }

    static boolean mayThrow(int op) {
        return arrayRead(op) || op >= Opcodes.IASTORE && op <= Opcodes.SASTORE
                || op >= Opcodes.GETSTATIC && op <= Opcodes.MONITOREXIT
                || op == Opcodes.MULTIANEWARRAY || op == Opcodes.LDC
                || op == Opcodes.IDIV || op == Opcodes.IREM || op == Opcodes.LDIV || op == Opcodes.LREM;
    }
}
