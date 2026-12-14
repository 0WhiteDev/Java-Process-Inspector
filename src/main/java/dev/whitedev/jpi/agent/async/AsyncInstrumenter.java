package dev.whitedev.jpi.agent.async;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public final class AsyncInstrumenter {
    private static final String RUNTIME = Type.getInternalName(AsyncRuntime.class);
    private static final String THREAD = "java/lang/Thread";
    private static final String RUNNABLE = "Ljava/lang/Runnable;";
    private static final String CALLABLE = "Ljava/util/concurrent/Callable;";
    private static final Set<String> EXECUTORS = new HashSet<>(Arrays.asList(
            "Executor", "ExecutorService", "ScheduledExecutorService", "ThreadPoolExecutor",
            "ScheduledThreadPoolExecutor", "AbstractExecutorService", "ForkJoinPool"));

    private AsyncInstrumenter() {
    }

    public static Result instrument(byte[] bytes, long epoch, String definition) throws IOException {
        if (bytes.length > 4 * 1024 * 1024) throw new IOException("Async tracer class exceeds 4 MiB");
        ClassReader reader = new ClassReader(bytes);
        ClassNode type = new ClassNode();
        reader.accept(type, 0);
        int sites = 0;
        for (MethodNode method : type.methods) {
            AbstractInsnNode[] instructions = method.instructions.toArray();
            Frame<SourceValue>[] frames = threadFrames(type.name, method, instructions);
            int base = method.maxLocals;
            for (int i = 0; i < instructions.length; i++) {
                if (!(instructions[i] instanceof MethodInsnNode)) continue;
                MethodInsnNode call = (MethodInsnNode) instructions[i];
                String site = site(type.name, method, call, definition);
                if (THREAD.equals(call.owner) && "start".equals(call.name) && "()V".equals(call.desc)
                        && call.getOpcode() == Opcodes.INVOKEVIRTUAL) {
                    InsnList prefix = new InsnList();
                    prefix.add(new InsnNode(Opcodes.DUP));
                    prefix.add(new LdcInsnNode(epoch));
                    prefix.add(new LdcInsnNode(site));
                    prefix.add(hook("startingThread", "(Ljava/lang/Thread;JLjava/lang/String;)V"));
                    method.instructions.insertBefore(call, prefix);
                } else {
                    Type[] arguments = Type.getArgumentTypes(call.desc);
                    if (arguments.length == 0) continue;
                    String wrapper = wrapper(call, arguments[0].getDescriptor());
                    boolean thread = "threadBody".equals(wrapper);
                    if (wrapper == null || thread && !retainsThread(frames, instructions, i, arguments.length))
                        continue;
                    InsnList before = new InsnList();
                    int slot = base;
                    int[] locals = new int[arguments.length];
                    for (int j = 1; j < arguments.length; j++) {
                        locals[j] = slot;
                        slot += arguments[j].getSize();
                    }
                    for (int j = arguments.length - 1; j >= 1; j--)
                        before.add(new VarInsnNode(arguments[j].getOpcode(Opcodes.ISTORE), locals[j]));
                    before.add(new LdcInsnNode(epoch));
                    before.add(new LdcInsnNode(site));
                    String task = arguments[0].getDescriptor();
                    before.add(hook(wrapper, "(" + task + "JLjava/lang/String;)" + task));
                    int bodySlot = slot;
                    if (thread) {
                        before.add(new InsnNode(Opcodes.DUP));
                        before.add(new VarInsnNode(Opcodes.ASTORE, slot++));
                        InsnList after = new InsnList();
                        after.add(new InsnNode(Opcodes.DUP));
                        after.add(new VarInsnNode(Opcodes.ALOAD, bodySlot));
                        after.add(new LdcInsnNode(epoch));
                        after.add(hook("bindThread", "(Ljava/lang/Thread;Ljava/lang/Runnable;J)V"));
                        method.instructions.insert(call, after);
                    }
                    for (int j = 1; j < arguments.length; j++)
                        before.add(new VarInsnNode(arguments[j].getOpcode(Opcodes.ILOAD), locals[j]));
                    if (slot > 65535) throw new IOException("Async tracer local variable limit exceeded");
                    method.maxLocals = Math.max(method.maxLocals, slot);
                    method.instructions.insertBefore(call, before);
                }
                if (++sites > 500) throw new IOException("Async tracer exceeds 500 call sites in this definition");
            }
        }
        if (sites == 0) return new Result(bytes, 0);
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        type.accept(writer);
        return new Result(writer.toByteArray(), sites);
    }

    private static Frame<SourceValue>[] threadFrames(String owner, MethodNode method, AbstractInsnNode[] instructions) {
        boolean needsFrames = false;
        for (AbstractInsnNode instruction : instructions) {
            if (instruction instanceof MethodInsnNode && isThreadConstructor((MethodInsnNode) instruction)) {
                needsFrames = true;
                break;
            }
        }
        if (!needsFrames || instructions.length > 4000 || (long) instructions.length * (method.maxLocals + method.maxStack) > 160000)
            return null;
        try {
            return new Analyzer<>(new SourceInterpreter()).analyze(owner, method);
        } catch (AnalyzerException | RuntimeException ignored) {
            return null;
        }
    }

    private static boolean retainsThread(Frame<SourceValue>[] frames, AbstractInsnNode[] instructions, int call, int arguments) {
        if (frames == null || frames[call] == null) return false;
        Frame<SourceValue> frame = frames[call];
        int position = frame.getStackSize() - arguments - 1;
        if (position < 1) return false;
        AbstractInsnNode retained = origin(frame.getStack(position - 1));
        AbstractInsnNode receiver = origin(frame.getStack(position));
        if (receiver == null || receiver.getOpcode() != Opcodes.DUP) return false;
        for (int i = 0; i < call; i++) {
            if (instructions[i] != receiver) continue;
            if (frames[i] == null || frames[i].getStackSize() == 0) return false;
            AbstractInsnNode allocation = origin(frames[i].getStack(frames[i].getStackSize() - 1));
            return (retained == receiver || retained == allocation) && allocation instanceof TypeInsnNode
                    && allocation.getOpcode() == Opcodes.NEW && THREAD.equals(((TypeInsnNode) allocation).desc);
        }
        return false;
    }

    private static AbstractInsnNode origin(SourceValue value) {
        return value.insns.size() == 1 ? value.insns.iterator().next() : null;
    }

    private static boolean isThreadConstructor(MethodInsnNode call) {
        return THREAD.equals(call.owner) && "<init>".equals(call.name)
                && ("(Ljava/lang/Runnable;)V".equals(call.desc) || "(Ljava/lang/Runnable;Ljava/lang/String;)V".equals(call.desc));
    }

    private static String wrapper(MethodInsnNode call, String first) {
        if (isThreadConstructor(call)) return "threadBody";
        String prefix = "java/util/concurrent/";
        if (!call.owner.startsWith(prefix)) return null;
        String owner = call.owner.substring(prefix.length());
        if ("CompletableFuture".equals(owner) || "CompletionStage".equals(owner)) {
            if (RUNNABLE.equals(first) && ("runAsync".equals(call.name) || "thenRunAsync".equals(call.name)))
                return "runnable";
            if ("Ljava/util/function/Supplier;".equals(first) && "supplyAsync".equals(call.name)) return "supplier";
            if ("Ljava/util/function/Function;".equals(first)
                    && ("thenApplyAsync".equals(call.name) || "thenComposeAsync".equals(call.name))) return "function";
            if ("Ljava/util/function/Consumer;".equals(first) && "thenAcceptAsync".equals(call.name)) return "consumer";
            return null;
        }
        if (!EXECUTORS.contains(owner) || call.getOpcode() == Opcodes.INVOKESTATIC) return null;
        if (!"execute".equals(call.name) && !"submit".equals(call.name) && !"schedule".equals(call.name)) return null;
        if (RUNNABLE.equals(first)) return "runnable";
        if (CALLABLE.equals(first)) return "callable";
        return null;
    }

    private static MethodInsnNode hook(String name, String descriptor) {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, RUNTIME, name, descriptor, false);
    }

    private static String site(String owner, MethodNode method, MethodInsnNode invocation, String id) {
        String value = id + " " + owner + "." + method.name + method.desc + " -> " + invocation.owner + "." + invocation.name;
        value = value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
        return value.length() > 240 ? value.substring(0, 237) + "..." : value;
    }

    public static final class Result {
        public final byte[] bytes;
        public final int sites;

        Result(byte[] bytes, int sites) {
            this.bytes = bytes;
            this.sites = sites;
        }
    }
}
