package dev.whitedev.jpi.analysis.dataflow;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TryCatchBlockNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class BytecodeDataFlowAnalyzer {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int MAX_INSTRUCTIONS = 1200;

    private BytecodeDataFlowAnalyzer() {
    }

    public static DefUseGraph analyze(byte[] bytes, String name, String descriptor) throws IOException {
        return analyze(bytes, name, descriptor, System.nanoTime() + 2_000_000_000L);
    }

    static DefUseGraph analyze(byte[] bytes, String name, String descriptor, long deadline) throws IOException {
        if (bytes == null || bytes.length > MAX_BYTES)
            throw new IOException("Data Flow requires up to 4 MiB of class bytecode.");
        try {
            ClassReader reader = new ClassReader(bytes);
            MethodNode[] selected = new MethodNode[1];
            reader.accept(new ClassVisitor(Opcodes.ASM9) {
                @Override
                public MethodVisitor visitMethod(int access, String member, String signature, String generic, String[] exceptions) {
                    if (!member.equals(name) || !signature.equals(descriptor)) return null;
                    selected[0] = new MethodNode(Opcodes.ASM9, access, member, signature, generic, exceptions);
                    return selected[0];
                }
            }, ClassReader.SKIP_FRAMES);
            MethodNode method = selected[0];
            if (method == null) throw new IOException("The exact method was not found in the bytecode.");
            int size = method.instructions.size();
            if (size == 0) throw new IOException("This method has no bytecode.");
            if (size > MAX_INSTRUCTIONS || (long) size * (method.maxLocals + method.maxStack) > 160_000)
                throw new IOException("The method exceeds the Data Flow instruction or frame budget.");
            long handlerCoverage = 0;
            for (TryCatchBlockNode handler : method.tryCatchBlocks) {
                int start = method.instructions.indexOf(handler.start);
                int end = method.instructions.indexOf(handler.end);
                if (start < 0 || end < start || (handlerCoverage += end - start) > 100_000)
                    throw new IOException("The method exceeds the Data Flow exception handler budget.");
            }
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction.getOpcode() == Opcodes.JSR || instruction.getOpcode() == Opcodes.RET)
                    throw new IOException("Legacy JSR/RET subroutines are not supported by Data Flow.");
            }
            return analyze(reader.getClassName(), method, deadline);
        } catch (RuntimeException | AnalyzerException error) {
            Throwable detail = error.getCause() instanceof BudgetExceeded ? error.getCause() : error;
            throw new IOException("Data Flow could not analyze this method: " + detail.getMessage(), error);
        }
    }

    private static DefUseGraph analyze(String owner, MethodNode method, long deadline) throws AnalyzerException {
        var interpreter = new OperandSources(deadline);
        int size = method.instructions.size();
        BitSet[] normal = ControlDependencies.rows(size, size);
        BitSet[] exceptional = ControlDependencies.rows(size, size);
        var analyzer = new Analyzer<SourceValue>(interpreter) {
            @Override
            protected void newControlFlowEdge(int from, int to) {
                interpreter.checkBudget();
                normal[from].set(to);
            }

            @Override
            protected boolean newControlFlowExceptionEdge(int from, TryCatchBlockNode handler) {
                interpreter.checkBudget();
                if (!MemoryDependencies.mayThrow(method.instructions.get(from).getOpcode())) return false;
                exceptional[from].set(method.instructions.indexOf(handler.handler));
                return true;
            }
        };
        Frame<SourceValue>[] frames = analyzer.analyze(owner, method);
        var sites = new ArrayList<DefUseGraph.Site>();
        var instructions = new ArrayList<AbstractInsnNode>();
        var indexes = new IdentityHashMap<AbstractInsnNode, Integer>();
        interpreter.origins.forEach((instruction, name) -> {
            indexes.put(instruction, sites.size());
            sites.add(new DefUseGraph.Site(name, true));
            instructions.add(null);
        });
        int ordinal = 0;
        int line = -1;
        for (int i = 0; i < size; i++) {
            AbstractInsnNode instruction = method.instructions.get(i);
            if (instruction instanceof LineNumberNode number) line = number.line;
            if (instruction.getOpcode() < 0) continue;
            indexes.put(instruction, sites.size());
            sites.add(new DefUseGraph.Site(InstructionLabel.format(instruction, ordinal++, line), frames[i] != null));
            instructions.add(instruction);
        }
        List<List<Integer>> inputs = links(sites.size());
        List<List<Integer>> users = links(sites.size());
        List<List<Integer>> conditions = links(sites.size());
        List<List<Integer>> memory = links(sites.size());
        List<List<Integer>> handlers = links(sites.size());
        List<List<List<Integer>>> operandSources = new ArrayList<>();
        for (int i = 0; i < sites.size(); i++) operandSources.add(List.of());
        Map<Integer, List<DefUseGraph.CallInput>> callInputs = new HashMap<>();
        Map<Integer, DefUseGraph.Call> calls = new LinkedHashMap<>();
        List<Integer> returns = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            interpreter.checkBudget();
            AbstractInsnNode instruction = method.instructions.get(i);
            if (frames[i] == null || instruction.getOpcode() < 0) continue;
            int consumer = indexes.get(instruction);
            interpreter.consumed = new ArrayList<>();
            interpreter.arguments = List.of();
            int opcode = instruction.getOpcode();
            if (opcode == Opcodes.POP || opcode == Opcodes.POP2) {
                int top = frames[i].getStackSize() - 1;
                SourceValue value = frames[i].getStack(top);
                interpreter.use(value);
                if (opcode == Opcodes.POP2 && value.size == 1) interpreter.use(frames[i].getStack(top - 1));
            }
            new Frame<>(frames[i]).execute(instruction, interpreter);
            if (opcode >= Opcodes.IRETURN && opcode <= Opcodes.ARETURN) returns.add(consumer);
            if (instruction instanceof MethodInsnNode call) {
                calls.put(consumer, new DefUseGraph.Call(call.owner, call.name, call.desc,
                        opcode == Opcodes.INVOKESTATIC || opcode == Opcodes.INVOKESPECIAL));
            } else if (instruction instanceof InvokeDynamicInsnNode call) {
                calls.put(consumer, new DefUseGraph.Call("<dynamic>", call.name, call.desc, false));
            }
            List<List<Integer>> raw = new ArrayList<>();
            Map<SourceValue, List<Integer>> selected = new HashMap<>();
            for (SourceValue value : interpreter.consumed) {
                List<Integer> sources = producers(value, indexes);
                raw.add(sources);
                if (sources.isEmpty()) continue;
                if (selected.containsKey(value)) continue;
                if (sources.size() > 1 && sites.size() >= 2_400) interpreter.partial = true;
                if (sources.size() > 1 && sites.size() < 2_400) {
                    int phi = sites.size();
                    sites.add(new DefUseGraph.Site("phi (" + sources.size() + " reaching definitions)", true));
                    instructions.add(null);
                    operandSources.add(List.of());
                    inputs.add(new ArrayList<>(sources));
                    users.add(new ArrayList<>());
                    conditions.add(new ArrayList<>());
                    memory.add(new ArrayList<>());
                    handlers.add(new ArrayList<>());
                    for (int source : sources) users.get(source).add(phi);
                    sources = List.of(phi);
                }
                selected.put(value, sources);
                for (int source : sources) {
                    if (inputs.get(consumer).contains(source)) continue;
                    inputs.get(consumer).add(source);
                    users.get(source).add(consumer);
                }
            }
            operandSources.set(consumer, raw);
            if (!interpreter.arguments.isEmpty()) {
                boolean receiver = instruction instanceof MethodInsnNode && opcode != Opcodes.INVOKESTATIC;
                var operands = new ArrayList<DefUseGraph.CallInput>();
                int argument = 1;
                for (SourceValue value : interpreter.arguments) {
                    operands.add(new DefUseGraph.CallInput(receiver ? "Receiver" : "Argument " + argument++,
                            selected.getOrDefault(value, List.of())));
                    receiver = false;
                }
                callInputs.put(consumer, List.copyOf(operands));
            }
        }
        interpreter.consumed = null;
        boolean incompleteControl = ControlDependencies.fill(method, indexes, normal, conditions, interpreter::checkBudget);
        ControlDependencies.exceptional(method, indexes, normal, exceptional, handlers, interpreter::checkBudget);
        MemoryDependencies.link(method, indexes, normal, exceptional, memory, inputs, operandSources, instructions, interpreter::checkBudget);
        for (int read = 0; read < memory.size(); read++) {
            for (int write : memory.get(read)) {
                inputs.get(read).add(write);
                users.get(write).add(read);
            }
        }
        List<Integer> parameters = interpreter.parameters.entrySet().stream().sorted(Map.Entry.comparingByKey())
                .map(entry -> indexes.get(entry.getValue())).toList();
        return new DefUseGraph(sites, inputs, users, conditions, callInputs, interpreter.partial || incompleteControl,
                new DefUseGraph.Details(memory, handlers, calls, parameters, returns, List.of()));
    }

    private static List<Integer> producers(SourceValue value, Map<AbstractInsnNode, Integer> indexes) {
        return value.insns.stream().map(indexes::get).filter(id -> id != null).sorted().toList();
    }

    private static List<List<Integer>> links(int count) {
        List<List<Integer>> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) rows.add(new ArrayList<>());
        return rows;
    }

    private static final class OperandSources extends SourceInterpreter {
        private final long deadline;
        private final Map<Integer, LabelNode> parameters = new HashMap<>();
        private final Map<AbstractInsnNode, String> origins = new LinkedHashMap<>();
        private List<SourceValue> consumed;
        private List<? extends SourceValue> arguments = List.of();
        private boolean partial;

        OperandSources(long deadline) {
            super(Opcodes.ASM9);
            this.deadline = deadline;
        }

        void checkBudget() {
            if (Thread.currentThread().isInterrupted() || System.nanoTime() >= deadline)
                throw new BudgetExceeded();
        }

        @Override
        public SourceValue newParameterValue(boolean instance, int local, Type type) {
            LabelNode label = parameters.computeIfAbsent(local, slot -> new LabelNode());
            origins.put(label, instance && local == 0 ? "Receiver this (slot 0)"
                    : "Argument at local slot " + local + " " + type.getDescriptor());
            return new SourceValue(type.getSize(), label);
        }

        @Override
        public SourceValue newExceptionValue(TryCatchBlockNode handler, Frame<SourceValue> frame, Type type) {
            origins.put(handler.handler, "Caught exception at handler");
            return new SourceValue(1, handler.handler);
        }

        @Override
        public SourceValue merge(SourceValue left, SourceValue right) {
            checkBudget();
            SourceValue value = super.merge(left, right);
            if (value.insns.size() <= 32) return value;
            partial = true;
            Set<AbstractInsnNode> bounded = new LinkedHashSet<>(left.insns);
            for (AbstractInsnNode instruction : right.insns) {
                if (bounded.size() == 32) break;
                bounded.add(instruction);
            }
            return new SourceValue(value.size, bounded);
        }

        private void use(SourceValue value) {
            if (consumed != null && value != null) consumed.add(value);
        }

        @Override
        public SourceValue copyOperation(AbstractInsnNode instruction, SourceValue value) {
            use(value);
            return super.copyOperation(instruction, value);
        }

        @Override
        public SourceValue unaryOperation(AbstractInsnNode instruction, SourceValue value) {
            use(value);
            return super.unaryOperation(instruction, value);
        }

        @Override
        public SourceValue binaryOperation(AbstractInsnNode instruction, SourceValue left, SourceValue right) {
            use(left);
            use(right);
            return super.binaryOperation(instruction, left, right);
        }

        @Override
        public SourceValue ternaryOperation(AbstractInsnNode instruction, SourceValue first, SourceValue second, SourceValue third) {
            use(first);
            use(second);
            use(third);
            return super.ternaryOperation(instruction, first, second, third);
        }

        @Override
        public SourceValue naryOperation(AbstractInsnNode instruction, List<? extends SourceValue> values) {
            values.forEach(this::use);
            if (consumed != null && (instruction instanceof MethodInsnNode || instruction instanceof InvokeDynamicInsnNode))
                arguments = values;
            return super.naryOperation(instruction, values);
        }

        @Override
        public void returnOperation(AbstractInsnNode instruction, SourceValue value, SourceValue expected) {
            use(value);
        }
    }

    private static final class BudgetExceeded extends RuntimeException {
        BudgetExceeded() {
            super("The analysis exceeded its two-second budget.");
        }
    }
}
