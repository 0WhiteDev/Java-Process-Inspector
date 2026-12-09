package dev.whitedev.jpi.analysis.dataflow;

import dev.whitedev.jpi.cases.InvestigationCase;
import dev.whitedev.jpi.evidence.EvidenceStore.Symbol;
import dev.whitedev.jpi.ui.timeline.TimelineEvent;
import dev.whitedev.jpi.ui.timeline.TimelineSource;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BytecodeDataFlowAnalyzerTest {
    @Test
    void joinsLocalDefinitionsAndSeparatesDataFromControl() throws Exception {
        DefUseGraph graph = graph("select", "(ZJJ)J");
        int condition = site(graph, "IFEQ");
        int multiply = site(graph, "LMUL");
        int add = site(graph, "LADD");
        int result = site(graph, "LRETURN");
        int left = site(graph, "Argument at local slot 1");
        int right = site(graph, "Argument at local slot 3");
        int flag = site(graph, "Argument at local slot 0");
        assertTrue(graph.backward(result).containsAll(List.of(multiply, add, left, right)));
        assertTrue(graph.backward(result).stream().anyMatch(index ->
                graph.sites().get(index).label().startsWith("phi ")));
        assertFalse(graph.backward(result).contains(flag));
        assertTrue(graph.forward(left).contains(result));
        assertFalse(graph.forward(left).contains(add));
        assertTrue(graph.backward(condition).contains(flag));
        assertEquals(List.of(condition), graph.conditions().get(multiply));
        assertEquals(List.of(condition), graph.conditions().get(add));
        assertTrue(graph.conditions().get(result).isEmpty());
    }

    @Test
    void followsCallResultsIntoConsumerAndTracksCaughtExceptionInput() throws Exception {
        DefUseGraph graph = graph("parse", "(Ljava/lang/String;)I");
        int parse = site(graph, "parseInt");
        int multiply = site(graph, "IMUL");
        assertTrue(graph.backward(multiply).contains(parse));
        assertTrue(graph.backward(parse).contains(site(graph, "Argument at local slot 0")));
        assertTrue(graph.forward(parse).contains(multiply));
        assertFalse(graph.users().get(site(graph, "Caught exception")).isEmpty());
        assertTrue(graph.details().exceptional().get(site(graph, "hashCode")).contains(parse));
        assertThrows(IOException.class, () -> graph("parse", "(I)I"));
    }

    @Test
    void distinguishesIndividualCallArguments() throws Exception {
        DefUseGraph graph = graph("max", "(II)I");
        var arguments = graph.callInputs().get(site(graph, "Math.max"));
        assertEquals(2, arguments.size());
        int first = site(graph, "Argument at local slot 0");
        int second = site(graph, "Argument at local slot 1");
        assertTrue(graph.backward(arguments.getFirst()).contains(first));
        assertFalse(graph.backward(arguments.getFirst()).contains(second));
        assertTrue(graph.backward(arguments.getLast()).contains(second));
        assertFalse(graph.backward(arguments.getLast()).contains(first));
    }

    @Test
    void rejectsMethodsOverTheInstructionBudget() {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V21, Opcodes.ACC_PUBLIC, "Large", null, "java/lang/Object", null);
        var method = writer.visitMethod(Opcodes.ACC_STATIC, "many", "()V", null, null);
        method.visitCode();
        for (int i = 0; i < 1200; i++) method.visitInsn(Opcodes.NOP);
        method.visitInsn(Opcodes.RETURN);
        method.visitMaxs(0, 0);
        method.visitEnd();
        writer.visitEnd();
        assertThrows(IOException.class, () -> BytecodeDataFlowAnalyzer.analyze(writer.toByteArray(), "many", "()V"));
    }

    @Test
    void followsPossibleMemoryStoresButPrunesDisjointArraysAndConstantIndexes() throws Exception {
        DefUseGraph fields = graph("field", "(I)I");
        int readField = site(fields, "GETFIELD");
        assertEquals(List.of(site(fields, "PUTFIELD")), fields.details().memory().get(readField));
        DefUseGraph arrays = graph("array", "(I)I");
        int readArray = site(arrays, "IALOAD");
        assertEquals(1, arrays.details().memory().get(readArray).size());
        assertTrue(arrays.backward(readArray).contains(site(arrays, "Argument at local slot 0")));
    }

    @Test
    void expandsExactCallsAndKeepsAmbiguousDefinitionBoundaries() throws Exception {
        byte[] caller = bytes(Fixture.class);
        var root = new InvestigationCase.Definition("c:caller", Fixture.class.getName(), "loader");
        var callee = new InvestigationCase.Definition("c:callee", Helper.class.getName(), "loader");
        var duplicate = new InvestigationCase.Definition("c:other", Helper.class.getName(), "loader");
        byte[] helper = bytes(Helper.class);
        DefUseGraph live = InterproceduralAnalyzer.live(caller, root.id(), "local", "(I)I");
        int returned = site(live, "IRETURN");
        assertTrue(live.backward(returned).stream().anyMatch(index -> live.sites().get(index).label().contains("IMUL")));

        var archive = new InvestigationCase(new InvestigationCase.Manifest(2, "Fixture", 1, 2, false, List.of()),
                null, List.of(root, callee), Map.of(root.id(), caller, callee.id(), helper), List.of(), List.of(),
                null, "", List.of(), "", List.of(), List.of());
        var expanded = InterproceduralAnalyzer.offline(archive, root, "external", "(I)I");
        assertTrue(expanded.backward(site(expanded, "IRETURN")).stream().anyMatch(index ->
                expanded.sites().get(index).label().contains(callee.id())));
        var ambiguous = new InvestigationCase(archive.manifest(), null, List.of(root, callee, duplicate),
                Map.of(root.id(), caller, callee.id(), helper, duplicate.id(), helper), List.of(), List.of(),
                null, "", List.of(), "", List.of(), List.of());
        var stopped = InterproceduralAnalyzer.offline(ambiguous, root, "external", "(I)I");
        assertTrue(stopped.partial());
        assertFalse(stopped.sites().stream().anyMatch(site -> site.label().contains(callee.id())));
    }

    @Test
    void correlatesOnlyExactRecordedDefinitionsWithoutCountingOneCallTwice() {
        String owner = Fixture.class.getName();
        var event = new TimelineEvent("enter", 1, TimelineSource.TRACE, "", "42", "", "", "", "", "ENTER", "",
                new Symbol("c:a", owner, "local", "(I)I"));
        var same = new InvestigationCase.Trace(42, 0, 1, 0, "return", "c:a", owner, "local", "(I)I", "");
        var other = new InvestigationCase.Trace(43, 0, 1, 0, "return", "c:b", owner, "local", "(I)I", "");
        var result = FlowObservations.read("c:a", "local", "(I)I", List.of(event), List.of(same, other));
        assertEquals(1, result.matchedCalls());
        assertEquals(List.of("42"), result.callIds());
    }

    private static DefUseGraph graph(String method, String descriptor) throws IOException {
        return BytecodeDataFlowAnalyzer.analyze(bytes(Fixture.class), method, descriptor);
    }

    private static byte[] bytes(Class<?> type) throws IOException {
        try (InputStream input = type.getResourceAsStream("/" + type.getName().replace('.', '/') + ".class")) {
            assertNotNull(input);
            return input.readAllBytes();
        }
    }

    private static int site(DefUseGraph graph, String label) {
        for (int i = 0; i < graph.sites().size(); i++) {
            if (graph.sites().get(i).label().contains(label)) return i;
        }
        throw new AssertionError("Missing site: " + label);
    }

    static final class Fixture {
        private int stored;

        int field(int value) {
            stored = value;
            return stored;
        }

        static int array(int value) {
            int[] first = new int[2];
            int[] second = new int[2];
            first[0] = 100;
            second[1] = 200;
            first[1] = value;
            return first[1];
        }

        static int local(int value) {
            return transform(value);
        }

        static int external(int value) {
            return Helper.transform(value);
        }

        static int transform(int value) {
            return value * 7;
        }

        static long select(boolean flag, long left, long right) {
            long value;
            if (flag) value = left * 2;
            else value = right + 3;
            return value;
        }

        static int parse(String value) {
            try {
                return Integer.parseInt(value) * 1000;
            } catch (NumberFormatException error) {
                return error.hashCode();
            }
        }

        static int max(int a, int b) {
            return Math.max(a + 1, b * 2);
        }
    }

    static final class Helper {
        static int transform(int value) {
            return value + 9;
        }
    }
}
